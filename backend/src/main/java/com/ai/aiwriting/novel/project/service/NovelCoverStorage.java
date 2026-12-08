package com.ai.aiwriting.novel.project.service;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.common.exception.NovelErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 小说封面存储相关
 * */
@Service
public class NovelCoverStorage {
    private static final String URL_PREFIX = "/api/novel/novel-covers/";
    private static final Pattern COVER_FILENAME = Pattern.compile("[a-f0-9-]{36}\\.(jpg|png)");
    private final Path directory;

    public NovelCoverStorage(@Value("${app.novel.cover-storage-dir:uploads/novel-covers}") String directory) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
    }

    public String save(MultipartFile file) {
        if (file == null) return null;
        if (file.isEmpty() || file.getSize() > 5L * 1024 * 1024) throw new BizException(NovelErrorCode.INVALID_COVER);
        byte[] encoded;
        String extension;
        try (var input = file.getInputStream(); ImageInputStream imageInput = ImageIO.createImageInputStream(input)) {
            if (imageInput == null) throw new BizException(NovelErrorCode.INVALID_COVER);
            var readers = ImageIO.getImageReaders(imageInput);
            if (!readers.hasNext()) throw new BizException(NovelErrorCode.INVALID_COVER);
            var reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!format.equals("png") && !format.equals("jpeg")) throw new BizException(NovelErrorCode.INVALID_COVER);
                extension = format.equals("jpeg") ? "jpg" : "png";
                reader.setInput(imageInput);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > 4096 || height > 4096) throw new BizException(NovelErrorCode.INVALID_COVER);
                var image = reader.read(0);
                if (image == null) throw new BizException(NovelErrorCode.INVALID_COVER);
                var output = new ByteArrayOutputStream();
                if (!ImageIO.write(image, format, output)) throw new BizException(NovelErrorCode.INVALID_COVER);
                encoded = output.toByteArray();
            } finally {
                reader.dispose();
            }
        } catch (IOException exception) {
            throw new BizException(NovelErrorCode.INVALID_COVER, exception);
        }
        String filename = UUID.randomUUID() + "." + extension;
        Path destination = path(filename);
        try {
            Files.createDirectories(directory);
            Files.write(destination, encoded, StandardOpenOption.CREATE_NEW);
            return URL_PREFIX + filename;
        } catch (IOException exception) {
            delete(URL_PREFIX + filename);
            throw new BizException(NovelErrorCode.COVER_STORAGE_FAILED, exception);
        }
    }

    public Path path(String filename) {
        if (!COVER_FILENAME.matcher(filename).matches())
            throw new BizException(CommonErrorCode.NOT_FOUND);
        return directory.resolve(filename);
    }

    public String url(String filename) {
        path(filename);
        return URL_PREFIX + filename;
    }

    public void delete(String url) {
        if (url == null || !url.startsWith(URL_PREFIX)) return;
        String filename = url.substring(URL_PREFIX.length());
        if (!COVER_FILENAME.matcher(filename).matches()) return;
        try {
            Files.deleteIfExists(directory.resolve(filename));
        } catch (IOException exception) {
            org.slf4j.LoggerFactory.getLogger(NovelCoverStorage.class)
                    .error("Failed to remove novel cover {}", url, exception);
        }
    }
}
