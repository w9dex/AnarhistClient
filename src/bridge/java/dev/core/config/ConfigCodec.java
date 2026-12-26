package dev.core.config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

public final class ConfigCodec {
    private static final byte[] MAGIC = { 'R', 'H', 'T', 'L' };
    private static final byte VERSION_XOR = 1;
    private static final String SHARE_PREFIX = "RHTL1.";
    private static final int MAX_SHARE_CODE = 400_000;
    private static final int MAX_SHARED_JSON = 2_000_000;
    private static final byte[] KEY = "ruhtles:config:7f3a91c2".getBytes(StandardCharsets.US_ASCII);

    private ConfigCodec() {
    }

    public static byte[] encode(String json) {
        byte[] data = json.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[MAGIC.length + 1 + data.length];
        System.arraycopy(MAGIC, 0, out, 0, MAGIC.length);
        out[MAGIC.length] = VERSION_XOR;
        System.arraycopy(xor(data), 0, out, MAGIC.length + 1, data.length);
        return out;
    }

    public static String decode(byte[] bytes) {
        if (bytes.length > MAGIC.length && Arrays.equals(bytes, 0, MAGIC.length, MAGIC, 0, MAGIC.length)) {
            byte version = bytes[MAGIC.length];
            byte[] data = Arrays.copyOfRange(bytes, MAGIC.length + 1, bytes.length);

            return switch (version) {
                case VERSION_XOR -> new String(xor(data), StandardCharsets.UTF_8);
                default -> throw new IllegalArgumentException("Config is encoded with an unknown version " + version);
            };
        }

        String text = new String(bytes, StandardCharsets.UTF_8).strip();
        if (text.startsWith("﻿")) text = text.substring(1).strip();
        if (text.startsWith("{")) return text;

        throw new IllegalArgumentException("Not a config file");
    }

    public static String toShareCode(String json) {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION, true);
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (DeflaterOutputStream out = new DeflaterOutputStream(packed, deflater)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deflater.end();
        }
        return SHARE_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(packed.toByteArray());
    }

    public static String fromShareCode(String code) {
        String text = code.strip();
        if (!text.startsWith(SHARE_PREFIX) || text.length() > MAX_SHARE_CODE) throw new IllegalArgumentException("Not a config code");
        byte[] packed = Base64.getUrlDecoder().decode(text.substring(SHARE_PREFIX.length()));
        Inflater inflater = new Inflater(true);
        try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(packed), inflater)) {
            byte[] json = in.readNBytes(MAX_SHARED_JSON + 1);
            if (json.length > MAX_SHARED_JSON) throw new IllegalArgumentException("The config code unpacks to too much");
            return new String(json, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("The config code is damaged", e);
        } finally {
            inflater.end();
        }
    }

    private static byte[] xor(byte[] data) {
        byte[] out = new byte[data.length];
        for (int i = 0; i < data.length; i++) {
            out[i] = (byte) (data[i] ^ KEY[i % KEY.length] ^ (i * 31 + 7));
        }
        return out;
    }
}
