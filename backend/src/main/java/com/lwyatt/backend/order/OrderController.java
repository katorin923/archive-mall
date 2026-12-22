package com.lwyatt.backend.order;

import com.lwyatt.backend.order.Checkout.Item;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api")
public class OrderController {
    private final Checkout checkout;
    private final OrderQueries orders;
    public OrderController(Checkout checkout, OrderQueries orders) { this.checkout = checkout; this.orders = orders; }

    @PostMapping("/checkout/preview")
    @PreAuthorize("hasRole('customer')")
    public Checkout.Quote preview(Principal account, @RequestBody @NotEmpty List<@NotNull @Valid Item> items) {
        return checkout.preview(account.getName(), items);
    }

    @PostMapping("/orders")
    @PreAuthorize("hasRole('customer')")
    public Checkout.Created create(Principal account, @Valid @RequestBody Checkout.Submit request) {
        return checkout.create(account.getName(), request);
    }

    @ExceptionHandler(Checkout.QuoteChanged.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Checkout.Quote changed(Checkout.QuoteChanged error) { return error.quote(); }

    @GetMapping("/orders")
    public List<OrderQueries.Summary> list(Principal account, @RequestParam(required=false) String status,
                                            @Min(1) @RequestParam(defaultValue="1") int page) {
        return orders.list(account.getName(), status, page);
    }

    @GetMapping("/orders/{orderNo}")
    public OrderQueries.Detail detail(Principal account, @PathVariable String orderNo) {
        return orders.detail(account.getName(), orderNo);
    }

    @GetMapping("/console/orders")
    @PreAuthorize("hasRole('admin')")
    public List<OrderQueries.Summary> staffList(@RequestParam(required=false) String status, @Min(1) @RequestParam(defaultValue="1") int page) {
        return orders.list(null, status, page);
    }

    @GetMapping("/console/orders/{orderNo}")
    @PreAuthorize("hasRole('admin')")
    public OrderQueries.Detail staffDetail(@PathVariable String orderNo) { return orders.detail(null, orderNo); }
}
