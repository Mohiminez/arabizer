package app.arabizer;

import java.io.ByteArrayOutputStream;

/** أدوات الصوت: شدة الصوت وتغليف PCM كملف WAV (جافا خالصة). */
final class Audio {
    private Audio() {}

    static double rms(short[] pcm, int length) {
        if (length <= 0) return 0;
        double sum = 0;
        for (int i = 0; i < length; i++) sum += (double) pcm[i] * pcm[i];
        return Math.sqrt(sum / length);
    }

    static byte[] wav(short[] pcm, int length, int sampleRate) {
        int dataLength = length * 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + dataLength);
        writeAscii(out, "RIFF");
        writeInt(out, 36 + dataLength);
        writeAscii(out, "WAVEfmt ");
        writeInt(out, 16);
        writeShort(out, 1);            // PCM
        writeShort(out, 1);            // mono
        writeInt(out, sampleRate);
        writeInt(out, sampleRate * 2); // byte rate
        writeShort(out, 2);            // block align
        writeShort(out, 16);           // bits
        writeAscii(out, "data");
        writeInt(out, dataLength);
        for (int i = 0; i < length; i++) writeShort(out, pcm[i]);
        return out.toByteArray();
    }

    private static void writeAscii(ByteArrayOutputStream o, String s) {
        for (int i = 0; i < s.length(); i++) o.write(s.charAt(i));
    }

    private static void writeInt(ByteArrayOutputStream o, int v) {
        o.write(v & 0xff);
        o.write((v >> 8) & 0xff);
        o.write((v >> 16) & 0xff);
        o.write((v >> 24) & 0xff);
    }

    private static void writeShort(ByteArrayOutputStream o, int v) {
        o.write(v & 0xff);
        o.write((v >> 8) & 0xff);
    }
}
