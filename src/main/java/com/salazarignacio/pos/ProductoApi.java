package com.salazarignacio.pos;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling // reintento de facturas pendientes (FacturacionService)
public class ProductoApi {

    public static void main(String[] args) {
        SpringApplication.run(ProductoApi.class, args);
    }
}
