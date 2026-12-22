package com.lwyatt.backend.controller;

import com.lwyatt.backend.mapper.AccountMapper;
import com.lwyatt.backend.mapper.AccountMapper.Profile;
import com.lwyatt.backend.service.EmployeeAccounts;
import com.lwyatt.backend.service.ManagedProducts;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import static org.springframework.http.HttpStatus.*;
import static com.lwyatt.backend.service.ManagedProducts.invalid;

@RestController
@RequestMapping("/api/console")
public class ConsoleController {
    private static final String STAFF = "hasAnyRole('admin','stocker')";
    private static final String ADMIN = "hasRole('admin')";
    private final ManagedProducts products;
    private final EmployeeAccounts employees;
    private final AccountMapper accounts;

    public ConsoleController(ManagedProducts products, EmployeeAccounts employees, AccountMapper accounts) {
        this.products = products;
        this.employees = employees;
        this.accounts = accounts;
    }

    @GetMapping("/me") @PreAuthorize(STAFF)
    public Map<String,Object> me(@RequestAttribute Profile actor) {
        return Map.of("id", actor.id(), "name", actor.label(), "role", actor.role());
    }

    @GetMapping("/products") @PreAuthorize(STAFF)
    public List<Document> list() { return products.list(false); }

    @GetMapping("/products/{id}") @PreAuthorize(STAFF)
    public Document editable(@PathVariable String id) { return products.editable(oid(id)); }

    @GetMapping("/trash") @PreAuthorize(STAFF)
    public List<Document> trash() { return products.list(true); }

    @GetMapping("/products/{id}/history") @PreAuthorize(STAFF)
    public List<Document> history(@PathVariable String id, @RequestAttribute Profile actor) {
        return products.history(oid(id), actor);
    }

    @PostMapping("/products") @PreAuthorize(STAFF) @ResponseStatus(CREATED)
    public Map<String,String> create(@RequestBody Map<String,Object> body, @RequestAttribute Profile actor) {
        return Map.of("id",products.create(body, actor));
    }

    @PutMapping("/products/{id}") @PreAuthorize(STAFF) @ResponseStatus(NO_CONTENT)
    public void edit(@PathVariable String id, @RequestBody Map<String,Object> body, @RequestAttribute Profile actor) {
        products.edit(oid(id), body, actor);
    }

    @PutMapping("/products/{id}/price") @PreAuthorize(ADMIN) @ResponseStatus(NO_CONTENT)
    public void price(@PathVariable String id, @RequestBody Map<String,Object> body, @RequestAttribute Profile actor) {
        keys(body,"price");
        products.price(oid(id), body.get("price"), actor);
    }

    @PutMapping("/products/{id}/status")
    @PreAuthorize(ADMIN + " or (hasRole('stocker') and #body['status'] == 'listed')")
    @ResponseStatus(NO_CONTENT)
    public void status(@PathVariable String id, @RequestBody Map<String,Object> body, @RequestAttribute Profile actor) {
        keys(body,"status");
        products.publish(oid(id), string(body,"status"), actor);
    }

    @PostMapping("/products/{id}/receipts") @PreAuthorize(STAFF) @ResponseStatus(NO_CONTENT)
    public void receive(@PathVariable String id, @RequestBody Map<String,Object> body, @RequestAttribute Profile actor) {
        keys(body,"quantity","requestId");
        products.receive(oid(id), body.get("quantity"), string(body,"requestId"), actor);
    }

    @DeleteMapping("/products/{id}") @PreAuthorize(STAFF) @ResponseStatus(NO_CONTENT)
    public void delete(@PathVariable String id, @RequestAttribute Profile actor) { products.delete(oid(id), actor); }

    @PostMapping("/products/{id}/restore") @PreAuthorize(STAFF) @ResponseStatus(NO_CONTENT)
    public void restore(@PathVariable String id, @RequestAttribute Profile actor) { products.restore(oid(id), actor); }

    @GetMapping("/stockers") @PreAuthorize(ADMIN)
    public List<AccountMapper.Stocker> stockers() { return accounts.stockers(); }

    @PostMapping("/stockers") @PreAuthorize(ADMIN) @ResponseStatus(CREATED)
    public void createStocker(@RequestBody Map<String,Object> body) {
        keys(body,"username","password","displayName");
        employees.create(string(body,"username"), string(body,"password"),
                body.containsKey("displayName") ? string(body,"displayName") : null);
    }

    @PostMapping("/stockers/{id}/password") @PreAuthorize(ADMIN)
    public Map<String,String> reset(@PathVariable long id, @RequestBody Map<String,Object> body) {
        keys(body,"password");
        String generated = employees.reset(id, body.containsKey("password") ? string(body,"password") : null);
        return generated == null ? Map.of() : Map.of("initialPassword", generated);
    }

    @PostMapping("/stockers/{id}/disable") @PreAuthorize(ADMIN) @ResponseStatus(NO_CONTENT)
    public void disable(@PathVariable long id) { employees.disable(id); }

    private static ObjectId oid(String id) {
        if (!ObjectId.isValid(id)) throw invalid();
        return new ObjectId(id);
    }

    private static void keys(Map<String,Object> body, String... allowed) {
        if (!Set.of(allowed).containsAll(body.keySet())) throw invalid();
    }

    private static String string(Map<String,Object> body, String key) {
        if (!(body.get(key) instanceof String value)) throw invalid();
        return value;
    }
}
