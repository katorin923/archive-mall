package com.lwyatt.backend.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;

/** 已登录的员工上传商品图片。公开地址由内容决定，换图后可立即避开旧的浏览器缓存。 */
@RestController
@RequestMapping("/api/console/product-images")
public class ProductImageController {
    private final Path directory;

    public ProductImageController(@Value("${mall.product-media-directory}") String mediaRoot) {
        directory = Path.of(mediaRoot).toAbsolutePath().normalize().resolve("uploads");
    }

    @PostMapping(consumes = "multipart/form-data")
    public Map<String, String> upload(@RequestParam("file") MultipartFile file) throws IOException, NoSuchAlgorithmException {
        if (file.getSize() > 10 * 1024 * 1024) throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE);
        String extension = imageFormat(file);
        byte[] bytes = file.getBytes();
        var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        var name = hash + "." + extension;
        var destination = directory.resolve(name);
        if (!Files.exists(destination)) {
            Files.createDirectories(directory);
            var temp = Files.createTempFile(directory, ".upload-", ".tmp");
            try {
                Files.write(temp, bytes);
                Files.move(temp, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        }
        return Map.of("image", "/media/products/uploads/" + name);
    }

    private static String imageFormat(MultipartFile file) throws IOException {
        try (var data = file.getInputStream(); var stream = new MemoryCacheImageInputStream(data)) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
            var reader = readers.next();
            try {
                var extension = switch (reader.getFormatName().toLowerCase(java.util.Locale.ROOT)) {
                    case "jpeg" -> "jpg";
                    case "png" -> "png";
                    case "webp" -> "webp";
                    default -> throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
                };
                reader.setInput(stream, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > 32_000_000) throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE);
                reader.read(0);
                return extension;
            } catch (IOException | IllegalArgumentException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "图片损坏或无法读取", e);
            } finally {
                reader.dispose();
            }
        }
    }
}
