package com.example.manager_room.util;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Invoice;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.Comparator;

/**
 * Thao tác với file PDF đã xuất: Mở / Chia sẻ / Lưu vào máy (Phần 4A).
 * File nằm trong cache/pdf/ và được chia sẻ qua FileProvider (không cần quyền lưu trữ).
 * "Lưu vào máy" dùng bộ chọn nơi lưu của hệ thống (Storage Access Framework), chạy trên mọi phiên bản Android.
 *
 * Phải tạo đối tượng này lúc khởi tạo Activity/Fragment (khai báo field: new PdfActions(this)),
 * vì registerForActivityResult phải được gọi trước khi màn hình STARTED.
 */
public class PdfActions {
    private static final String MIME = "application/pdf";
    private static final long MAX_AGE_MS = 24L * 60 * 60 * 1000;
    private static final int MAX_FILES = 20;

    private interface ContextSupplier {
        Context get();
    }

    private static class CreatePdf extends ActivityResultContract<String, Uri> {
        @NonNull
        @Override
        public Intent createIntent(@NonNull Context context, @NonNull String name) {
            return new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(MIME)
                    .putExtra(Intent.EXTRA_TITLE, name);
        }

        @Nullable
        @Override
        public Uri parseResult(int resultCode, @Nullable Intent intent) {
            return resultCode == Activity.RESULT_OK && intent != null ? intent.getData() : null;
        }
    }

    private final ContextSupplier ctxSupplier;
    private final ActivityResultLauncher<String> saveLauncher;
    private File pendingFile;

    public PdfActions(@NonNull ComponentActivity activity) {
        ctxSupplier = () -> activity;
        saveLauncher = activity.registerForActivityResult(new CreatePdf(), this::onSaveResult);
    }

    public PdfActions(@NonNull Fragment fragment) {
        ctxSupplier = fragment::requireContext;
        saveLauncher = fragment.registerForActivityResult(new CreatePdf(), this::onSaveResult);
    }

    // ---------- Thư mục cache ----------

    public static File cacheDir(Context context) {
        File dir = new File(context.getCacheDir(), "pdf");
        if (!dir.exists()) //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        return dir;
    }

    // Dọn file PDF cũ (quá 24 giờ, hoặc ngoài 20 file mới nhất) để không đầy bộ nhớ
    public static void cleanOld(Context context) {
        File[] files = cacheDir(context).listFiles();
        if (files == null) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        long now = System.currentTimeMillis();
        for (int i = 0; i < files.length; i++) {
            if (i >= MAX_FILES || now - files[i].lastModified() > MAX_AGE_MS) {
                //noinspection ResultOfMethodCallIgnored
                files[i].delete();
            }
        }
    }

    public static Uri uriFor(Context context, File file) {
        return FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", file);
    }

    // ---------- Xuất hóa đơn rồi hiện hộp chọn thao tác ----------

    public void exportInvoice(Invoice invoice, String roomName, String tenantName) {
        Context ctx = context();
        if (ctx == null) return;
        Toast.makeText(ctx, R.string.pdf_creating, Toast.LENGTH_SHORT).show();
        PdfExporter.exportInvoiceToPdf(ctx, invoice, roomName, tenantName, new PdfExporter.Callback() {
            @Override
            public void onReady(File file) {
                show(file);
            }

            @Override
            public void onError(String message) {
                Context c = context();
                if (c != null) {
                    Toast.makeText(c, c.getString(R.string.pdf_error, message), Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    // ---------- Hộp chọn: Mở / Chia sẻ / Lưu vào máy ----------

    public void show(File file) {
        Context ctx = context();
        if (ctx == null) return;
        pendingFile = file;
        CharSequence[] items = {
                ctx.getString(R.string.pdf_action_open),
                ctx.getString(R.string.pdf_action_share),
                ctx.getString(R.string.pdf_action_save)
        };
        new MaterialAlertDialogBuilder(ctx)
                .setTitle(file.getName())
                .setItems(items, (d, which) -> {
                    if (which == 0) open(file);
                    else if (which == 1) share(file);
                    else saveLauncher.launch(file.getName());
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void open(File file) {
        Context ctx = context();
        if (ctx == null) return;
        Uri uri = uriFor(ctx, file);
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri(file.getName(), uri));
        if (!(ctx instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(ctx, R.string.pdf_no_viewer, Toast.LENGTH_LONG).show();
        }
    }

    private void share(File file) {
        Context ctx = context();
        if (ctx == null) return;
        Uri uri = uriFor(ctx, file);
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType(MIME)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(file.getName(), uri));
        Intent chooser = Intent.createChooser(send, ctx.getString(R.string.pdf_share_title));
        if (!(ctx instanceof Activity)) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(chooser);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(ctx, R.string.pdf_no_share_target, Toast.LENGTH_LONG).show();
        }
    }

    private void onSaveResult(@Nullable Uri target) {
        if (target == null) return; // người dùng hủy
        Context ctx = context();
        if (ctx == null) return;
        File src = pendingFile;
        if (src == null || !src.exists()) {
            Toast.makeText(ctx, R.string.pdf_save_failed, Toast.LENGTH_LONG).show();
            return;
        }
        try (InputStream in = new FileInputStream(src);
             OutputStream out = ctx.getContentResolver().openOutputStream(target)) {
            if (out == null) throw new java.io.IOException("openOutputStream = null");
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            Toast.makeText(ctx, R.string.pdf_saved, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(ctx, R.string.pdf_save_failed, Toast.LENGTH_LONG).show();
        }
    }

    // null nếu màn hình đã bị đóng/gỡ (Fragment không còn gắn vào Activity)
    @Nullable
    private Context context() {
        try {
            return ctxSupplier.get();
        } catch (IllegalStateException e) {
            return null;
        }
    }
}
