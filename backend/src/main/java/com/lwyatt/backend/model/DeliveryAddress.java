package com.lwyatt.backend.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 地址簿和结算页共用的收货地址。
 * @param id 数据库分配的地址编号，仅在响应中输出
 * @param recipient 收货人姓名，最多 64 个字符
 * @param phone 本地址的联系电话，含 6 至 15 位数字，可带前导加号
 * @param region 省、市、区县等区域信息，最多 128 个字符
 * @param detail 街道、楼栋和门牌等详细地址，最多 255 个字符
 * @param preferred 服务端维护的首选标记，仅在响应中输出
 */
public record DeliveryAddress(
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Long id,
        @NotBlank @Size(max = 64) String recipient,
        @NotBlank @Pattern(regexp = "\\+?[0-9]{6,15}") String phone,
        @NotBlank @Size(max = 128) String region,
        @NotBlank @Size(max = 255) String detail,
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Boolean preferred) {
}
