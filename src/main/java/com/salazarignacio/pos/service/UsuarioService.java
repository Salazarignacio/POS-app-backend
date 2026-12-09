package com.salazarignacio.pos.service;

import com.salazarignacio.pos.dao.UsuarioDAO;
import com.salazarignacio.pos.model.Usuario;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Usuarios por cajero. Hay dos clases de usuario:
 * - el administrador principal, definido por ADMIN_USER / ADMIN_PASSWORD (siempre existe y no se puede
 *   desactivar desde la app: así nunca se pierde el acceso);
 * - los usuarios de la base (cajeros, encargados u otros administradores), que el administrador da de alta.
 * Los usuarios no se borran, se desactivan: las ventas guardan su nombre.
 */
@Service
public class UsuarioService {

    private static final ZoneId ZONA = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final Pattern NOMBRE_VALIDO = Pattern.compile("[\\p{L}0-9._-]{3,50}");
    private static final Set<String> ROLES = Set.of(Usuario.ADMIN, Usuario.ENCARGADO, Usuario.CAJERO);
    private static final int CONTRASENA_MINIMA = 6;

    private final UsuarioDAO dao;
    private final PasswordEncoder encoder;
    private final String adminPrincipal;

    public UsuarioService(UsuarioDAO dao, PasswordEncoder encoder, @Value("${app.auth.username}") String adminPrincipal) {
        this.dao = dao;
        this.encoder = encoder;
        this.adminPrincipal = adminPrincipal;
    }

    public boolean esAdminPrincipal(String nombre) {
        return nombre != null && nombre.equalsIgnoreCase(adminPrincipal);
    }

    /**
     * Rol actual de un usuario, leído en cada pedido: si el administrador lo desactiva o le cambia el rol,
     * el cambio vale al instante aunque el usuario tenga un token vigente. Devuelve null si no puede operar.
     */
    public String rolActual(String nombre) {
        if (esAdminPrincipal(nombre)) {
            return Usuario.ADMIN;
        }
        try {
            UsuarioDAO.ConHash u = dao.leerPorNombre(nombre);
            if (u == null || !Boolean.TRUE.equals(u.usuario().getActivo())) {
                return null;
            }
            return u.usuario().getRol();
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer el usuario: " + e.getMessage(), e);
        }
    }

    /** Usuario de la base con el hash de su contraseña, para el login. */
    public UsuarioDAO.ConHash buscarParaLogin(String nombre) {
        try {
            return dao.leerPorNombre(nombre);
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer el usuario: " + e.getMessage(), e);
        }
    }

    public List<Usuario> listar() {
        try {
            return dao.leerTodos();
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer los usuarios: " + e.getMessage(), e);
        }
    }

    public Usuario crear(Usuario datos) {
        if (datos == null) {
            throw new IllegalArgumentException("Faltan los datos del usuario");
        }
        String nombre = datos.getNombre() == null ? "" : datos.getNombre().trim();
        if (!NOMBRE_VALIDO.matcher(nombre).matches()) {
            throw new IllegalArgumentException(
                    "El nombre tiene que tener entre 3 y 50 letras o números, sin espacios (se puede usar . _ -)");
        }
        if (esAdminPrincipal(nombre)) {
            throw new IllegalArgumentException("Ese nombre es el del administrador principal");
        }
        validarContrasena(datos.getContrasena());
        String rol = validarRol(datos.getRol() == null ? Usuario.CAJERO : datos.getRol());

        try {
            if (dao.leerPorNombre(nombre) != null) {
                throw new IllegalArgumentException("Ya existe un usuario llamado " + nombre);
            }
            Usuario u = new Usuario();
            u.setNombre(nombre);
            u.setRol(rol);
            u.setActivo(true);
            u.setCreado(LocalDateTime.now(ZONA).withNano(0));
            dao.crear(u, encoder.encode(datos.getContrasena()));
            return u;
        } catch (SQLException e) {
            throw new RuntimeException("Error al crear el usuario: " + e.getMessage(), e);
        }
    }

    /**
     * Cambia rol, estado o contraseña (lo que venga). Un usuario no puede quitarse a sí mismo
     * el rol de administrador ni desactivarse, para no quedarse afuera por error.
     */
    public Usuario actualizar(long id, Usuario cambios, String quienPide) {
        if (cambios == null) {
            throw new IllegalArgumentException("Faltan los datos a cambiar");
        }
        try {
            Usuario u = dao.leer(id);
            if (u == null) {
                return null;
            }
            boolean esElMismo = u.getNombre().equalsIgnoreCase(quienPide);
            if (cambios.getRol() != null) {
                String rol = validarRol(cambios.getRol());
                if (esElMismo && !rol.equals(u.getRol())) {
                    throw new IllegalArgumentException("No podés cambiar tu propio rol");
                }
                u.setRol(rol);
            }
            if (cambios.getActivo() != null) {
                if (esElMismo && !cambios.getActivo()) {
                    throw new IllegalArgumentException("No podés desactivar tu propio usuario");
                }
                u.setActivo(cambios.getActivo());
            }
            String hashNuevo = null;
            if (cambios.getContrasena() != null) {
                validarContrasena(cambios.getContrasena());
                hashNuevo = encoder.encode(cambios.getContrasena());
            }
            dao.actualizar(u, hashNuevo);
            return u;
        } catch (SQLException e) {
            throw new RuntimeException("Error al actualizar el usuario: " + e.getMessage(), e);
        }
    }

    private static void validarContrasena(String contrasena) {
        if (contrasena == null || contrasena.length() < CONTRASENA_MINIMA) {
            throw new IllegalArgumentException("La contraseña tiene que tener al menos " + CONTRASENA_MINIMA + " caracteres");
        }
    }

    private static String validarRol(String rol) {
        String r = rol.trim().toUpperCase();
        if (!ROLES.contains(r)) {
            throw new IllegalArgumentException("Rol inválido: tiene que ser ADMIN, ENCARGADO o CAJERO");
        }
        return r;
    }
}
