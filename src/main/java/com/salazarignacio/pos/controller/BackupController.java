package com.salazarignacio.pos.controller;

import com.salazarignacio.pos.service.BackupService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Estado de las copias de seguridad de la base: solo para administradores (ver SecurityConfig). */
@RestController
@RequestMapping("/api/backups")
public class BackupController {

    @Autowired
    private BackupService backupService;

    @GetMapping("/estado")
    public BackupService.EstadoBackup estado() {
        return backupService.estado();
    }
}
