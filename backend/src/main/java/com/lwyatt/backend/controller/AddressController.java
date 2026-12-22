package com.lwyatt.backend.controller;

import com.lwyatt.backend.mapper.AddressMapper;
import com.lwyatt.backend.model.DeliveryAddress;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.List;

/** 管理登录账号的收货地址，并为结算页解析本次使用的地址。 */
@RestController
@RequestMapping("/api/addresses")
public class AddressController {
    /** 所有地址读写均以当前登录名限定归属。 */
    private final AddressMapper addresses;

    /**
     * 接入收货地址的数据访问接口。
     * @param addresses 读写账号地址簿的 Mapper
     */
    public AddressController(AddressMapper addresses) {
        this.addresses = addresses;
    }

    /**
     * 列出当前账号保存的全部收货地址。
     * @param account 当前请求的已登录账号
     * @return 按地址编号从大到小排列的列表，地址簿为空时返回空列表
     */
    @GetMapping
    public List<DeliveryAddress> list(Principal account) {
        return addresses.list(account.getName());
    }

    /**
     * 优先使用本次结算选中的地址。未指定或无法在当前账号下找到时，回退到首选地址。
     * @param account 本次结算使用的已登录账号
     * @param id 本次选择的地址编号，可省略
     * @return 有可用地址时返回 200 和地址，两种查询均无结果时返回 204
     */
    @GetMapping("/current")
    public ResponseEntity<DeliveryAddress> current(Principal account, @RequestParam(required = false) Long id) {
        String owner = account.getName();
        DeliveryAddress address = id == null ? null : addresses.find(owner, id);
        if (address == null) address = addresses.preferred(owner);
        return address == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(address);
    }

    /**
     * 创建地址。同一账号的新增和首选变更共用账号行锁，确保只有第一条地址自动成为首选。
     * @param account 新地址所属的已登录账号
     * @param address 通过校验的收货人、联系电话、地区和详细地址
     * @return 含数据库编号及实际首选状态的新地址
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public DeliveryAddress create(Principal account, @Valid @RequestBody DeliveryAddress address) {
        String owner = account.getName();
        addresses.lockOwner(owner);
        addresses.insert(owner, address, !addresses.hasAddresses(owner));
        return addresses.justCreated(owner);
    }

    /**
     * 在同一事务中清除原首选标记，并将指定地址设为首选。
     * @param account 当前请求的已登录账号
     * @param id 要设为首选的地址编号
     * @throws ResponseStatusException 当前账号没有该地址时返回 404
     */
    @PutMapping("/{id}/preferred")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void setPreferred(Principal account, @PathVariable long id) {
        String owner = account.getName();
        addresses.lockOwner(owner);
        if (addresses.find(owner, id) == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        addresses.clearPreferred(owner);
        addresses.setPreferred(owner, id);
    }

    /**
     * 更新指定地址的收货信息，保留其首选状态。
     * @param account 当前请求的已登录账号
     * @param id 要编辑的地址编号
     * @param address 替换原值的收货人、电话、地区和详细地址
     * @throws ResponseStatusException 当前账号没有该地址时返回 404
     */
    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(Principal account, @PathVariable long id, @Valid @RequestBody DeliveryAddress address) {
        if (addresses.update(account.getName(), id, address) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    /**
     * 移除地址。若删除的是首选地址，则将剩余地址中编号最小的一条设为首选。
     * @param account 当前请求的已登录账号
     * @param id 要删除的地址编号，当前账号没有该地址时也返回 204
     */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(Principal account, @PathVariable long id) {
        String owner = account.getName();
        addresses.lockOwner(owner);
        DeliveryAddress address = addresses.find(owner, id);
        if (address == null) return;
        addresses.delete(owner, id);
        if (address.preferred()) addresses.preferFirstRemaining(owner);
    }
}
