package com.lwyatt.backend.config;

import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 配置商品图片的公开访问路径。图片保存在本地目录，由 Spring MVC 提供。 */
@Configuration
public class ProductMediaConfig implements WebMvcConfigurer {
    /** 商品图片所在目录的绝对路径。 */
    private final Path directory;

    /**
     * 从应用配置读取图片目录，并将其转换为绝对路径。
     * @param directory 配置项 {@code mall.product-media-directory} 指定的目录
     */
    public ProductMediaConfig(@Value("${mall.product-media-directory}") String directory) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
    }

    /**
     * 将 {@code /media/products/} 下的请求映射到商品图片目录，并保留其子目录结构。
     * @param registry Spring MVC 的静态资源映射注册表
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String root = directory.toUri().toString();
        registry.addResourceHandler("/media/products/**")
                .addResourceLocations(root.endsWith("/") ? root : root + "/");
    }
}
