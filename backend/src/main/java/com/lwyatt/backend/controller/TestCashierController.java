package com.lwyatt.backend.controller;

import com.lwyatt.backend.mapper.AccountMapper.Profile;
import com.lwyatt.backend.service.OrderLifecycle;
import com.lwyatt.backend.service.TestPaymentChannel;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.context.annotation.Profile({"dev & !prod", "test & !prod"})
@RequestMapping("/api/orders")
public class TestCashierController {
    private final OrderLifecycle lifecycle;
    private final TestPaymentChannel cashier;

    public TestCashierController(OrderLifecycle lifecycle, TestPaymentChannel cashier) {
        this.lifecycle = lifecycle;
        this.cashier = cashier;
    }

    @PostMapping("/{orderNo}/test-pay")
    public OrderLifecycle.Status capture(@RequestAttribute Profile actor, @PathVariable String orderNo) {
        return lifecycle.testPay(actor.id(), orderNo, cashier);
    }
}
