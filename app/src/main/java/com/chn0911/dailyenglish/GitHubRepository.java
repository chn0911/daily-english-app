package com.chn0911.dailyenglish;

import android.content.Context;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.HttpsURLConnection;

final class GitHubRepository {
    static final ExecutorService SYNC = Executors.newSingleThreadExecutor();
    static final ExecutorService FILES = Executors.newFixedThreadPool(3);
    static final ExecutorService OFFLINE = Executors.newSingleThreadExecutor();
    static final String TOKEN_URL = "https://github.com/settings/personal-access-tokens/new";
    private static final String API = "https://api.github.com/repos/chn0911/daily-english";
    private static final int ASSET_SCHEMA = 2;
    private static final int MAX_TREE = 12 * 1024 * 1024;
    private static final long MAX_ASSET = 100L * 1024 * 1024;
    private static final String JSON = "application/vnd.github+json";

    static final class Catalog {
        final List<Lesson> lessons;
        final String etag;
        final long checkedAt;

        Catalog(List<Lesson> lessons, String etag, long checkedAt) {
            this.lessons = lessons;
            this.etag = etag;
            this.checkedAt = checkedAt;
        }
    }

    private final Context context;
    private final AtomicFile catalog;
    private final GitHubToken tokens;

    GitHubRepository(Context context) {
        this.context = context.getApplicationContext();
        catalog = new AtomicFile(new File(this.context.getFilesDir(), "catalog.json"));
        tokens = new GitHubToken(this.context);
    }

    Catalog current() throws Exception {
        try {
            JSONObject data = new JSONObject(new String(catalog.readFully(), StandardCharsets.UTF_8));
            return new Catalog(Lesson.parse(data.getJSONArray("tree"), data.optJSONObject("topics")),
                    data.optString("etag"), data.optLong("checkedAt"));
        } catch (FileNotFoundException missing) {
            return new Catalog(Collections.emptyList(), "", 0);
        }
    }

    boolean connected() {
        try {
            return !tokens.read().isEmpty();
        } catch (Exception unavailable) {
            return false;
        }
    }

    void connect(String token) throws Exception {
        refresh(token, false);
        tokens.write(token);
    }

    void disconnect() throws Exception {
        tokens.write("");
    }

    void refresh(boolean force) throws Exception {
        String token = tokens.read();
        if (token.isEmpty()) return;
        if (!force && System.currentTimeMillis() - current().checkedAt < 15 * 60 * 1000L) {
            // v1.3 cached trees excluded JSON. Refresh once after upgrading even within the TTL.
            try {
                JSONObject previous = new JSONObject(new String(catalog.readFully(), StandardCharsets.UTF_8));
                if (previous.optInt("assetSchema") == ASSET_SCHEMA) return;
            } catch (Exception ignored) { }
        }
        refresh(token, true);
    }

    private void refresh(String token, boolean conditional) throws Exception {
        JSONObject previous;
        try { previous = new JSONObject(new String(catalog.readFully(), StandardCharsets.UTF_8)); }
        catch (Exception missing) { previous = new JSONObject(); }
        String etag = conditional && previous.optInt("assetSchema") == ASSET_SCHEMA && previous.optBoolean("metadataComplete") ? previous.optString("etag") : "";
        HttpsURLConnection request = request("/git/trees/main?recursive=1", token, JSON);
        if (!etag.isEmpty()) request.setRequestProperty("If-None-Match", etag);
        JSONObject next;
        try {
            if (request.getResponseCode() == 304) {
                next = new JSONObject(new String(catalog.readFully(), StandardCharsets.UTF_8));
            } else {
                JSONObject response = json(request);
                JSONArray source = response.getJSONArray("tree");
                if (response.optBoolean("truncated")) {
                    source = new JSONArray();
                    collectTree(response.getString("sha"), "", 0, token, source);
                }
                JSONArray relevant = new JSONArray();
                for (int i = 0; i < source.length(); i++) {
                    JSONObject entry = source.getJSONObject(i);
                    String path = entry.getString("path");
                    if ("blob".equals(entry.optString("type")) &&
                            (path.endsWith(".pdf") || path.endsWith(".mp3") || path.endsWith(".txt") || path.endsWith("_Vocabulary.json"))) {
                        relevant.put(entry);
                    }
                }
                Lesson.parse(relevant);
                next = new JSONObject()
                        .put("tree", relevant)
                        .put("assetSchema", ASSET_SCHEMA)
                        .put("etag", request.getHeaderField("ETag"));
                enrichTopics(next, previous, source, token);
            }
        } finally {
            request.disconnect();
        }
        next.put("checkedAt", System.currentTimeMillis());
        write(catalog, next.toString().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Topic metadata is independent of the PDF/audio payload. Reuse the last cached
     * result by README blob SHA; only one small README per newly added or edited Day batch.
     * A transient metadata failure keeps the English catalog and existing Korean titles.
     */
    private static void enrichTopics(JSONObject next, JSONObject previous, JSONArray source, String token)
            throws Exception {
        JSONObject oldCache = previous.optJSONObject("readmeTopics");
        JSONObject oldTopics = previous.optJSONObject("topics");
        JSONObject cache = new JSONObject();
        JSONObject topics = oldTopics == null ? new JSONObject() : new JSONObject(oldTopics.toString());
        boolean complete = true;
        java.util.regex.Pattern readme = java.util.regex.Pattern.compile(
                "^[0-9]{4}/[0-9]{2}/([0-9]{4}-[0-9]{2}-[0-9]{2})/README\\.md$");
        for (int i = 0; i < source.length(); i++) {
            JSONObject entry = source.getJSONObject(i);
            if (!"blob".equals(entry.optString("type"))) continue;
            String path = entry.optString("path"), sha = entry.optString("sha");
            java.util.regex.Matcher match = readme.matcher(path);
            if (!match.matches() || !sha.matches("[a-f0-9]{40}")) continue;
            String date = match.group(1), key = date + "/" + sha;
            JSONObject one = oldCache == null ? null : oldCache.optJSONObject(key);
            if (one == null) {
                HttpsURLConnection req = null;
                try {
                    req = request("/git/blobs/" + sha, token, "application/vnd.github.raw+json");
                    requireSuccess(req);
                    try (InputStream input = req.getInputStream();
                         ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                        copy(input, output, 256 * 1024);
                        one = Lesson.readmeTopics(date, new String(output.toByteArray(), StandardCharsets.UTF_8));
                    }
                } catch (Exception unavailable) {
                    complete = false;
                } finally {
                    if (req != null) req.disconnect();
                }
            }
            if (one == null) continue;
            cache.put(key, one);
            java.util.Iterator<String> keys = one.keys();
            while (keys.hasNext()) {
                String id = keys.next();
                topics.put(id, one.getString(id));
            }
        }
        next.put("topics", topics).put("readmeTopics", cache).put("metadataComplete", complete);
    }

    private static void collectTree(String sha, String prefix, int depth, String token, JSONArray result)
            throws Exception {
        if (!sha.matches("[a-f0-9]{40}")) throw new IOException("자료 목록 형식이 올바르지 않습니다.");
        HttpsURLConnection request = request("/git/trees/" + sha, token, JSON);
        JSONArray entries;
        try {
            JSONObject tree = json(request);
            if (tree.optBoolean("truncated")) throw new IOException("자료 목록이 너무 큽니다.");
            entries = tree.getJSONArray("tree");
        } finally {
            request.disconnect();
        }
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.getJSONObject(i);
            String name = entry.getString("path");
            if ("blob".equals(entry.getString("type")) && (depth == 4 || (depth == 3 && name.equals("README.md")))) {
                result.put(entry.put("path", prefix + name));
            } else if ("tree".equals(entry.getString("type")) && validFolder(depth, name)) {
                collectTree(entry.getString("sha"), prefix + name + "/", depth + 1, token, result);
            }
        }
    }

    private static boolean validFolder(int depth, String name) {
        switch (depth) {
            case 0: return name.matches("[0-9]{4}");
            case 1: return name.matches("[0-9]{2}");
            case 2: return name.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}");
            case 3: return name.matches("Day[0-9]+_.+");
            default: return false;
        }
    }

    File open(Lesson lesson, Lesson.Kind kind) throws Exception {
        Lesson.Asset asset = lesson.asset(kind);
        if (asset == null) throw new IOException("아직 이 자료가 올라오지 않았습니다.");
        File offline = offlineFile(lesson, kind);
        if (offline.isFile()) return offline;
        File cached = new File(context.getCacheDir(), asset.sha + kind.suffix);
        if (valid(cached, asset)) return cached;
        return fetch(cached, asset);
    }

    boolean isSaved(Lesson lesson) {
        File folder = offlineFolder(lesson);
        for (Lesson.Kind kind : Lesson.Kind.values()) {
            if (lesson.asset(kind) != null && !offlineFile(lesson, kind).isFile()) return false;
        }
        return new File(folder, "ready").isFile();
    }

    void save(Lesson lesson) throws Exception {
        File folder = offlineFolder(lesson);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("저장 공간을 열 수 없습니다.");
        for (Lesson.Kind kind : Lesson.Kind.values()) {
            if (lesson.asset(kind) == null) continue;
            File target = offlineFile(lesson, kind);
            if (target.isFile()) continue;
            File from = open(lesson, kind);
            File temporary = File.createTempFile("copy-", ".part", folder);
            try {
                Files.copy(from.toPath(), temporary.toPath(), StandardCopyOption.REPLACE_EXISTING);
                move(temporary, target);
            } finally {
                temporary.delete();
            }
        }
        write(new AtomicFile(new File(folder, "ready")), new byte[0]);
        File[] files = folder.listFiles();
        if (files == null) return;
        for (File file : files) {
            boolean current = file.getName().equals("ready");
            for (Lesson.Kind kind : Lesson.Kind.values()) {
                current |= lesson.asset(kind) != null && file.equals(offlineFile(lesson, kind));
            }
            if (!current) Files.deleteIfExists(file.toPath());
        }
    }

    void removeOffline(Lesson lesson) throws IOException {
        File folder = offlineFolder(lesson);
        File[] files = folder.listFiles();
        if (files == null) return;
        Files.deleteIfExists(new File(folder, "ready").toPath());
        for (File file : files) Files.deleteIfExists(file.toPath());
        Files.deleteIfExists(folder.toPath());
    }

    private File offlineFolder(Lesson lesson) {
        return new File(context.getFilesDir(), "offline/" + lesson.id);
    }

    private File offlineFile(Lesson lesson, Lesson.Kind kind) {
        return new File(offlineFolder(lesson), lesson.asset(kind).sha + kind.suffix);
    }

    private File fetch(File target, Lesson.Asset asset) throws Exception {
        String token = tokens.read();
        if (token.isEmpty()) throw new IOException("GitHub 연결 후 자료를 열 수 있습니다.");
        if (asset.size > MAX_ASSET) throw new IOException("자료 파일이 너무 큽니다.");
        File temporary = File.createTempFile("asset-", ".part", target.getParentFile());
        HttpsURLConnection request = null;
        try {
            request = request("/git/blobs/" + asset.sha, token, "application/vnd.github.raw+json");
            requireSuccess(request);
            try (InputStream input = request.getInputStream();
                 OutputStream output = new FileOutputStream(temporary)) {
                copy(input, output, asset.size);
            }
            if (!valid(temporary, asset)) throw new IOException("자료 전송이 중간에 끊겼습니다.");
            move(temporary, target);
            return target;
        } finally {
            if (request != null) request.disconnect();
            temporary.delete();
        }
    }

    private static boolean valid(File file, Lesson.Asset asset) {
        return file.isFile() && file.length() == asset.size;
    }

    private static void move(File from, File to) throws IOException {
        Files.move(from.toPath(), to.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    static void write(AtomicFile file, byte[] bytes) throws IOException {
        FileOutputStream stream = file.startWrite();
        try {
            stream.write(bytes);
            stream.getFD().sync();
            file.finishWrite(stream);
        } catch (IOException error) {
            file.failWrite(stream);
            throw error;
        }
    }

    private static HttpsURLConnection request(String path, String token, String accept) throws IOException {
        HttpsURLConnection request = (HttpsURLConnection) new URL(API + path).openConnection();
        request.setConnectTimeout(15000);
        request.setReadTimeout(20000);
        request.setInstanceFollowRedirects(false);
        request.setRequestProperty("Accept", accept);
        request.setRequestProperty("Authorization", "Bearer " + token);
        request.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        return request;
    }

    private static void requireSuccess(HttpsURLConnection request) throws IOException {
        switch (request.getResponseCode()) {
            case 200: return;
            case 401: case 404: throw new IOException("GitHub 토큰과 daily-english 읽기 권한을 확인해 주세요.");
            case 403: case 429: throw new IOException("GitHub 읽기 권한 또는 요청 한도를 확인해 주세요.");
            default: throw new IOException("GitHub에서 자료를 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.");
        }
    }

    private static JSONObject json(HttpsURLConnection request) throws Exception {
        requireSuccess(request);
        try (InputStream input = request.getInputStream();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            copy(input, output, MAX_TREE);
            return new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8));
        }
    }

    private static void copy(InputStream input, OutputStream output, long limit) throws IOException {
        byte[] buffer = new byte[32 * 1024];
        long length = 0;
        for (int read; (read = input.read(buffer)) != -1;) {
            length += read;
            if (length > limit) throw new IOException("자료 크기가 예상 범위를 벗어났습니다.");
            output.write(buffer, 0, read);
        }
    }
}
