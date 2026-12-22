package com.lwyatt.backend;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** 商店后端的启动入口。启动时扫描 Mapper 接口，由 MyBatis 根据接口上的 SQL 创建实现。 */
@SpringBootApplication
@MapperScan("com.lwyatt.backend.mapper")
public class BackendApplication {

	/**
	 * 启动 Spring 容器和接收 HTTP 请求的 Web 服务。
	 * @param args 启动参数，例如 {@code --server.port=8080}
	 */
	static void main(String[] args) {
		SpringApplication.run(BackendApplication.class, args);
	}

}
