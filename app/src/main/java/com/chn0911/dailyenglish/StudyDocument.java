package com.chn0911.dailyenglish;

import android.content.Context;
import android.util.AtomicFile;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

final class StudyDocument {
    private StudyDocument() {}

    static StudyContent read(Context context, File source, Lesson lesson, File script) throws IOException {
        StudyContent parsed = read(context, source, lesson);
        if (script != null && script.isFile()) {
            try {
                parsed.withDialogueScript(new String(java.nio.file.Files.readAllBytes(script.toPath()), StandardCharsets.UTF_8));
            } catch (IOException unavailable) {
                // PDF text is a useful offline fallback if the transcript is not cached.
            }
        }
        return parsed;
    }

    static StudyContent read(Context context, File source, Lesson lesson) throws IOException {
        File directory = new File(context.getCacheDir(), "study-text");
        AtomicFile cached = new AtomicFile(new File(directory, lesson.asset(Lesson.Kind.PDF).sha + ".txt"));
        try {
            return StudyContent.parse(new String(cached.readFully(), StandardCharsets.UTF_8), lesson.title);
        } catch (IOException unavailable) {
            // Extract again if Android evicted the cached text.
        }
        PDFBoxResourceLoader.init(context.getApplicationContext());
        String extracted;
        try (PDDocument document = PDDocument.load(source, MemoryUsageSetting.setupMainMemoryOnly(32 * 1024 * 1024))) {
            PDFTextStripper reader = new PDFTextStripper();
            reader.setSortByPosition(true);
            reader.setPageEnd("\f");
            extracted = reader.getText(document);
        }
        StudyContent parsed = StudyContent.parse(extracted, lesson.title);
        cache(directory, cached, extracted);
        return parsed;
    }

    private static synchronized void cache(File directory, AtomicFile file, String text) {
        if (!directory.isDirectory() && !directory.mkdirs()) return;
        try {
            GitHubRepository.write(file, text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException unavailable) {
            // The current lesson remains usable when storage is full.
        }
    }
}
