package com.lwyatt.backend.controller;

import com.lwyatt.backend.service.ProductCatalog;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;

/** 提供访客可访问的商品目录、搜索和详情接口。 */
@RestController
public class ProductController {
    /** 读取 MongoDB 商品文档的目录服务。 */
    private final ProductCatalog products;

    /**
     * 为商品列表、搜索和详情接口接入同一个商品目录。
     * @param products 读取商品资料和分页搜索结果的目录服务
     */
    public ProductController(ProductCatalog products) {
        this.products = products;
    }

    /**
     * 读取完整目录供前端展示商品卡片和推荐列表。
     * @return 按商品 ID 升序排列的摘要，省略图文详情字段
     */
    @GetMapping("/api/products")
    public List<Document> listProducts() {
        return products.list();
    }

    /**
     * 按关键词和分类筛选商品，并按请求的顺序返回一页摘要。
     * @param q 按字面匹配的关键词，留空时只按其余条件筛选
     * @param category 分类代码，留空时包含所有分类
     * @param sort 排序方式，默认使用推荐顺序
     * @param page 从 1 开始的页码，默认取第一页
     * @param pageSize 每页商品数，范围为 1 至 100，默认 24
     * @return 当前页的商品摘要和符合条件的商品总数
     */
    @GetMapping("/api/products/search")
    public ProductCatalog.SearchPage searchProducts(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "") String category,
            @RequestParam(defaultValue = "RECOMMENDED") ProductCatalog.SortOrder sort,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "24") @Min(1) @Max(100) int pageSize) {
        return products.search(q, category, sort, page, pageSize);
    }

    /**
     * 处理筛选参数类型错误和分页参数超出范围的请求。
     * @return 状态码为 400 的空响应
     */
    @ExceptionHandler({HandlerMethodValidationException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Void> invalidSearchParameters() {
        return ResponseEntity.badRequest().build();
    }

    /**
     * 按商品 ID 读取完整详情。此请求只访问商品目录。
     * @param id 商品 ObjectId 的 24 位十六进制表示
     * @return 找到时返回 200 和商品文档，找不到时返回 404
     */
    @GetMapping("/api/products/{id}")
    public ResponseEntity<Document> getProduct(@PathVariable String id) {
        if (!ObjectId.isValid(id)) return ResponseEntity.notFound().build();
        return ResponseEntity.ofNullable(products.find(new ObjectId(id)));
    }
}
