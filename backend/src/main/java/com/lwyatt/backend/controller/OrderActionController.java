package com.lwyatt.backend.controller;

import com.lwyatt.backend.mapper.AccountMapper.Profile;
import com.lwyatt.backend.service.OrderLifecycle;
import com.lwyatt.backend.service.OrderLifecycle.Cashier;
import com.lwyatt.backend.service.OrderLifecycle.Status;
import com.lwyatt.backend.service.PaymentChannel.Receipt;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class OrderActionController {
    private final OrderLifecycle lifecycle;

    public OrderActionController(OrderLifecycle lifecycle) { this.lifecycle = lifecycle; }

    @PostMapping("/orders/{orderNo}/pay")
    public Cashier pay(@RequestAttribute Profile actor, @PathVariable String orderNo) {
        return lifecycle.pay(actor.id(), orderNo);
    }

    @PostMapping("/orders/{orderNo}/refresh")
    public Status refresh(@RequestAttribute Profile actor, @PathVariable String orderNo) {
        return lifecycle.refresh(actor.id(), orderNo);
    }

    @PostMapping("/orders/{orderNo}/cancel")
    public Status cancel(@RequestAttribute Profile actor, @PathVariable String orderNo) {
        return lifecycle.cancel(actor.id(), orderNo);
    }

    @PostMapping("/orders/{orderNo}/receive")
    public Status receive(@RequestAttribute Profile actor, @PathVariable String orderNo) {
        return lifecycle.receive(actor.id(), orderNo);
    }

    @PostMapping("/payments/callback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void callback(@RequestBody Receipt receipt, @RequestHeader("X-Payment-Signature") String signature) {
        lifecycle.callback(receipt, signature);
    }

    public record Shipment(@NotBlank @Size(max=80) String carrier, @NotBlank @Size(max=120) String trackingNo) {}

    @PostMapping("/console/orders/{orderNo}/ship")
    @PreAuthorize("hasRole('admin')")
    public Status ship(@PathVariable String orderNo, @RequestBody @Valid Shipment shipment) {
        return lifecycle.ship(orderNo, shipment.carrier().strip(), shipment.trackingNo().strip());
    }

    @PostMapping("/console/orders/{orderNo}/cancel")
    @PreAuthorize("hasRole('admin')")
    public Status cancelAsAdmin(@PathVariable String orderNo) { return lifecycle.cancel(null, orderNo); }

    @PostMapping("/console/orders/{orderNo}/accept-return")
    @PreAuthorize("hasRole('admin')")
    public Status acceptReturn(@PathVariable String orderNo) { return lifecycle.acceptReturn(orderNo); }
}
