package app.arabizer;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.net.Uri;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** يجهّز المدخل: APK واحد، أو حزمة XAPK/APKS/APKM، أو تطبيق مثبت. */
final class Source {
    static File fromUri(Context context, Uri uri, File work) throws IOException {
        File file = new File(work, "input.bin");
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            Files.copy(in, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        File parts = new File(work, "parts");
        try (ZipFile zip = new ZipFile(file)) {
            if (zip.getEntry("AndroidManifest.xml") != null) return file;
            parts.mkdirs();
            int count = 0;
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                // الاسم فقط بدون مسار، حماية من zip slip
                String name = new File(entry.getName()).getName();
                if (entry.isDirectory() || !name.endsWith(".apk")) continue;
                try (InputStream in = zip.getInputStream(entry)) {
                    Files.copy(in, new File(parts, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                count++;
            }
            if (count == 0) throw new IOException("هذا مو ملف APK ولا XAPK/APKS صالح.");
        }
        return parts;
    }

    static File fromInstalled(Context context, String packageName, File work) throws Exception {
        ApplicationInfo info = context.getPackageManager().getApplicationInfo(packageName, 0);
        if (info.splitSourceDirs == null) return new File(info.sourceDir);
        File parts = new File(work, "parts");
        parts.mkdirs();
        Files.copy(new File(info.sourceDir).toPath(), new File(parts, "base.apk").toPath());
        for (String split : info.splitSourceDirs) {
            File file = new File(split);
            Files.copy(file.toPath(), new File(parts, file.getName()).toPath());
        }
        return parts;
    }

    /** يكتب الأصل كملف واحد؛ الأجزاء تنضغط بصيغة APKS. */
    static void export(File source, java.io.OutputStream out) throws IOException {
        if (!source.isDirectory()) {
            Files.copy(source.toPath(), out);
            return;
        }
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(out)) {
            for (File part : source.listFiles()) {
                zip.putNextEntry(new ZipEntry(part.getName()));
                Files.copy(part.toPath(), zip);
                zip.closeEntry();
            }
        }
    }

    static void delete(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) delete(child);
        file.delete();
    }
}
