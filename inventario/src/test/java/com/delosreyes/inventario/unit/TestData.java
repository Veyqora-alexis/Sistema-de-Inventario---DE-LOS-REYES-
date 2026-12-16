package com.delosreyes.inventario.unit;

import java.math.BigDecimal;

import com.delosreyes.inventario.modules.products.entity.Product;
import com.delosreyes.inventario.modules.roles.entity.Role;
import com.delosreyes.inventario.modules.users.entity.User;

/** Datos de prueba en memoria (no tocan ninguna base de datos). */
final class TestData {

    private TestData() {}

    static User user(String role) {
        Role r = new Role(1L);
        r.setName(role);
        User u = new User();
        u.setId(7L);
        u.setName("Cajero Prueba");
        u.setEmail("cajero@prueba.local");
        u.setRole(r);
        return u;
    }

    static Product product(long id, String code, String salePrice, int stock) {
        Product p = new Product();
        p.setId(id);
        p.setCode(code);
        p.setName("Producto " + code);
        p.setSalePrice(new BigDecimal(salePrice));
        p.setCostPrice(new BigDecimal(salePrice).multiply(new BigDecimal("0.6")));
        p.setStock(stock);
        p.setMinimumStock(2);
        p.setStatus(Product.Status.ACTIVE);
        return p;
    }
}
