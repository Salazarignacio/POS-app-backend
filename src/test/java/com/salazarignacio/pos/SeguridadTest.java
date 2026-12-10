package com.salazarignacio.pos;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.eq;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.salazarignacio.pos.config.SecurityConfig;
import com.salazarignacio.pos.controller.AuthController;
import com.salazarignacio.pos.controller.IaController;
import com.salazarignacio.pos.controller.ProductoController;
import com.salazarignacio.pos.controller.TurnoController;
import com.salazarignacio.pos.controller.UsuarioController;
import com.salazarignacio.pos.service.TurnoService;
import com.salazarignacio.pos.controller.VentaController;
import com.salazarignacio.pos.dao.UsuarioDAO;
import com.salazarignacio.pos.model.Usuario;
import com.salazarignacio.pos.service.UsuarioService;
import com.salazarignacio.pos.model.Venta;
import com.salazarignacio.pos.service.IaService;
import com.salazarignacio.pos.service.ProductoService;
import com.salazarignacio.pos.service.VentaService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Reglas de acceso de la demo: consultar es público, cambiar datos pide token.
 * Corre la capa web real (Spring Security + controllers) con los services simulados.
 */
@WebMvcTest(
        controllers = {ProductoController.class, VentaController.class, AuthController.class, IaController.class,
            UsuarioController.class, TurnoController.class,
            com.salazarignacio.pos.controller.StockController.class,
            com.salazarignacio.pos.controller.ProveedorController.class,
            com.salazarignacio.pos.controller.NegocioController.class,
            com.salazarignacio.pos.controller.FacturacionController.class,
            com.salazarignacio.pos.controller.PermisoController.class,
            com.salazarignacio.pos.controller.ConciliacionController.class,
            com.salazarignacio.pos.controller.BackupController.class},
        properties = {
            "app.auth.username=admin",
            "app.auth.password=clave-de-prueba",
            "app.auth.jwt-secret=clave-jwt-de-prueba-con-mas-de-32-caracteres",
            "app.cors.origins=https://*.vercel.app"
        })
@Import({SecurityConfig.class, UsuarioService.class, com.salazarignacio.pos.service.AutorizacionService.class,
    com.salazarignacio.pos.service.PermisoService.class})
class SeguridadTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @MockBean
    private ProductoService productoService;

    @MockBean
    private VentaService ventaService;

    @MockBean
    private IaService iaService;

    @MockBean
    private UsuarioDAO usuarioDAO;

    @MockBean
    private com.salazarignacio.pos.dao.PermisoDAO permisoDAO;

    @MockBean
    private TurnoService turnoService;

    @MockBean
    private com.salazarignacio.pos.service.StockService stockService;

    @MockBean
    private com.salazarignacio.pos.service.ProveedorService proveedorService;

    @MockBean
    private com.salazarignacio.pos.service.NegocioService negocioService;

    @MockBean
    private com.salazarignacio.pos.service.FacturacionService facturacionService;

    @MockBean
    private com.salazarignacio.pos.service.DevolucionService devolucionService;

    @MockBean
    private com.salazarignacio.pos.service.ImportacionService importacionService;

    @MockBean
    private com.salazarignacio.pos.service.ConciliacionService conciliacionService;

    @MockBean
    private com.salazarignacio.pos.service.BackupService backupService;

    private static final String HASH_CAJA = new BCryptPasswordEncoder().encode("clave-caja");

    private static final String PRODUCTO = "{\"codigo\":\"123\",\"articulo\":\"Yerba\",\"precio\":1500}";

    private String token() throws Exception {
        return token("admin", "clave-de-prueba");
    }

    // El login permite 5 intentos por minuto por IP: cada login de los tests usa una IP distinta
    private static final java.util.concurrent.atomic.AtomicInteger IP = new java.util.concurrent.atomic.AtomicInteger(1);

    private static org.springframework.test.web.servlet.request.RequestPostProcessor ipNueva() {
        String ip = "10.0." + (IP.get() / 250) + "." + (IP.getAndIncrement() % 250 + 1);
        return req -> {
            req.setRemoteAddr(ip);
            return req;
        };
    }

    private String token(String usuario, String contrasena) throws Exception {
        String respuesta = mvc.perform(post("/api/auth/login").with(ipNueva())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"" + usuario + "\",\"contrasena\":\"" + contrasena + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode cuerpo = json.readTree(respuesta);
        return cuerpo.get("token").asText();
    }

    /** Simula en la base un cajero "juan" (activo o no). */
    private void cajeroEnLaBase(boolean activo) throws Exception {
        Usuario juan = new Usuario();
        juan.setId(5L);
        juan.setNombre("juan");
        juan.setRol(Usuario.CAJERO);
        juan.setActivo(activo);
        when(usuarioDAO.leerPorNombre(eq("juan"))).thenReturn(new UsuarioDAO.ConHash(juan, HASH_CAJA));
    }

    /** Simula en la base una encargada "marta". */
    private void encargadaEnLaBase() throws Exception {
        Usuario marta = new Usuario();
        marta.setId(6L);
        marta.setNombre("marta");
        marta.setRol(Usuario.ENCARGADO);
        marta.setActivo(true);
        when(usuarioDAO.leerPorNombre(eq("marta"))).thenReturn(new UsuarioDAO.ConHash(marta, HASH_CAJA));
    }

    @Autowired
    private com.salazarignacio.pos.service.PermisoService permisoService;

    /** Los permisos quedan guardados en memoria entre tests: cada test arranca con los valores por defecto. */
    @org.junit.jupiter.api.BeforeEach
    void permisosPorDefecto() {
        permisoService.restablecer();
    }

    @Test
    void laEncargadaEditaProductosYVeVentasPeroNoBorraNiManejaUsuarios() throws Exception {
        encargadaEnLaBase();
        when(ventaService.hoy()).thenReturn(java.time.LocalDate.of(2026, 12, 1));
        String t = token("marta", "clave-caja");

        mvc.perform(post("/api/auth/login").with(ipNueva())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"marta\",\"contrasena\":\"clave-caja\",\"motivo\":\"retiro de $100\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rol").value("ENCARGADO"))
                .andExpect(jsonPath("$.permisos.PRODUCTO_EDITAR.estado").value("PERMITIDO"))
                .andExpect(jsonPath("$.permisos.PRODUCTO_BORRAR.estado").value("NO"));

        mvc.perform(post("/api/productos").header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content(PRODUCTO))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/ventas").header("Authorization", "Bearer " + t))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/productos/1").header("Authorization", "Bearer " + t))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("SIN_PERMISO"));
        mvc.perform(get("/api/usuarios").header("Authorization", "Bearer " + t))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/permisos").header("Authorization", "Bearer " + t))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/negocio").header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nombre\":\"Otro\"}"))
                .andExpect(status().isForbidden());
        // Sus propios permisos sí los puede consultar
        mvc.perform(get("/api/permisos/mios").header("Authorization", "Bearer " + t))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.permisos.STOCK_ENTRADA.estado").value("PERMITIDO"));
    }

    @Test
    void laEncargadaPuedeAutorizarEnLaCaja() throws Exception {
        cajeroEnLaBase(true);
        encargadaEnLaBase();
        mvc.perform(post("/api/auth/autorizar").with(ipNueva()).header("Authorization", "Bearer " + token("juan", "clave-caja"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"marta\",\"contrasena\":\"clave-caja\",\"motivo\":\"retiro de $100\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario").value("marta"));
    }

    @Test
    void importarUnaListaSigueElPermisoDeEditarProductos() throws Exception {
        String lista = "{\"proveedorId\":1,\"productos\":[{\"codigo\":\"779\",\"articulo\":\"Yerba\",\"precio\":1500}]}";
        when(importacionService.importar(any(), eq("marta")))
                .thenReturn(new com.salazarignacio.pos.model.ImportacionProductos.Resultado(1, 0, 0));

        cajeroEnLaBase(true);
        mvc.perform(post("/api/productos/importar").header("Authorization", "Bearer " + token("juan", "clave-caja"))
                        .contentType(MediaType.APPLICATION_JSON).content(lista))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("SIN_PERMISO"));

        encargadaEnLaBase();
        mvc.perform(post("/api/productos/importar").header("Authorization", "Bearer " + token("marta", "clave-caja"))
                        .contentType(MediaType.APPLICATION_JSON).content(lista))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creados").value(1));

        mvc.perform(post("/api/productos/importar").contentType(MediaType.APPLICATION_JSON).content(lista))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void elAdministradorCambiaLosPermisosYValenAlInstante() throws Exception {
        cajeroEnLaBase(true);
        String cajero = token("juan", "clave-caja");
        mvc.perform(post("/api/productos").header("Authorization", "Bearer " + cajero)
                        .contentType(MediaType.APPLICATION_JSON).content(PRODUCTO))
                .andExpect(status().isForbidden());

        String cambio = "[{\"rol\":\"CAJERO\",\"accion\":\"PRODUCTO_EDITAR\",\"estado\":\"PERMITIDO\"}]";
        // Un cajero no puede darse permisos
        mvc.perform(put("/api/permisos").header("Authorization", "Bearer " + cajero)
                        .contentType(MediaType.APPLICATION_JSON).content(cambio))
                .andExpect(status().isForbidden());

        // Lo que la base devuelve después de guardar
        when(permisoDAO.leerTodos()).thenReturn(List.of(
                new com.salazarignacio.pos.model.Permiso("CAJERO", "PRODUCTO_EDITAR", "PERMITIDO", null)));
        mvc.perform(put("/api/permisos").header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON).content(cambio))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.accion == 'PRODUCTO_EDITAR')].CAJERO.estado").value("PERMITIDO"));
        verify(permisoDAO).guardar(any());

        mvc.perform(post("/api/productos").header("Authorization", "Bearer " + cajero)
                        .contentType(MediaType.APPLICATION_JSON).content(PRODUCTO))
                .andExpect(status().isCreated());
    }

    private static final String VENTA = "{\"items\":[{\"articulo\":\"Pan\",\"precioUnitario\":1000,\"cantidad\":1}]}";

    @Test
    void elCajeroVendePeroNoEditaProductosNiVeUsuarios() throws Exception {
        cajeroEnLaBase(true);
        when(ventaService.registrar(any(), any())).thenAnswer(inv -> inv.getArgument(0));

        mvc.perform(post("/api/auth/login").with(ipNueva())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"juan\",\"contrasena\":\"clave-caja\",\"motivo\":\"retiro de $100\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rol").value("CAJERO"));
        String t = token("juan", "clave-caja");

        mvc.perform(post("/api/ventas").header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content(VENTA))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.usuario").value("juan"));
        mvc.perform(delete("/api/productos/1").header("Authorization", "Bearer " + t))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/productos").header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content(PRODUCTO))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/usuarios").header("Authorization", "Bearer " + t))
                .andExpect(status().isForbidden());
    }

    @Test
    void losDatosDelNegocioSonPublicosPeroSoloLosCambiaUnAdministrador() throws Exception {
        when(negocioService.leer()).thenReturn(new com.salazarignacio.pos.model.Negocio("Almacén Rosa", null, null));
        when(negocioService.guardar(any())).thenAnswer(inv -> inv.getArgument(0));
        String datos = "{\"nombre\":\"Almacén Rosa\"}";

        mvc.perform(get("/api/negocio"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Almacén Rosa"));
        mvc.perform(put("/api/negocio").contentType(MediaType.APPLICATION_JSON).content(datos))
                .andExpect(status().isUnauthorized());

        cajeroEnLaBase(true);
        String cajero = token("juan", "clave-caja");
        mvc.perform(put("/api/negocio").header("Authorization", "Bearer " + cajero)
                        .contentType(MediaType.APPLICATION_JSON).content(datos))
                .andExpect(status().isForbidden());

        mvc.perform(put("/api/negocio").header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON).content(datos))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Almacén Rosa"));
    }

    @Test
    void elCajeroPideAnularConAutorizacionYSoloElAdministradorVeLaFacturacion() throws Exception {
        cajeroEnLaBase(true);
        String cajero = token("juan", "clave-caja");
        String motivo = "{\"motivo\":\"cambio\"}";

        // La anulación llega al servicio con el rol y la autorización: ahí se decide si hace falta
        mvc.perform(post("/api/ventas/5/anular").header("Authorization", "Bearer " + cajero)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"cambio\",\"autorizacion\":\"firma\"}"))
                .andExpect(status().isOk());
        verify(devolucionService).anular(5L, "cambio", "juan", "CAJERO", "firma");
        mvc.perform(get("/api/facturacion/estado").header("Authorization", "Bearer " + cajero))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/facturacion/estado"))
                .andExpect(status().isUnauthorized());
        // La caja sí busca clientes y reintenta una factura que quedó pendiente
        mvc.perform(get("/api/facturacion/clientes?q=2040").header("Authorization", "Bearer " + cajero))
                .andExpect(status().isOk());
        mvc.perform(post("/api/facturacion/comprobantes/3/reintentar").header("Authorization", "Bearer " + cajero))
                .andExpect(status().isOk());
        mvc.perform(get("/api/facturacion/clientes?q=2040"))
                .andExpect(status().isUnauthorized());

        String admin = token();
        mvc.perform(post("/api/ventas/5/anular").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(motivo))
                .andExpect(status().isOk());
        verify(devolucionService).anular(5L, "cambio", "admin", "ADMIN", null);
        mvc.perform(get("/api/facturacion/estado").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk());
    }

    @Test
    void unDatoDeFacturaInvalidoFrenaLaVentaAntesDeRegistrarla() throws Exception {
        when(facturacionService.receptorDe(any())).thenThrow(new IllegalArgumentException("El CUIT no es válido"));
        mvc.perform(post("/api/ventas").header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON).content(VENTA))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("CUIT")));
        verify(ventaService, org.mockito.Mockito.never()).registrar(any(), any());
    }

    @Test
    void elCajeroCreaProveedoresPeroNoLosEditaNiBorra() throws Exception {
        cajeroEnLaBase(true);
        String t = token("juan", "clave-caja");
        String proveedor = "{\"nombre\":\"Distribuidora Sur\"}";

        mvc.perform(post("/api/proveedores").header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content(proveedor))
                .andExpect(status().isCreated());
        mvc.perform(put("/api/proveedores/1").header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content(proveedor))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/proveedores/1").header("Authorization", "Bearer " + t))
                .andExpect(status().isForbidden());
        // Sin sesión, nadie crea proveedores
        mvc.perform(post("/api/proveedores")
                        .contentType(MediaType.APPLICATION_JSON).content(proveedor))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void alDesactivarAlCajeroSuTokenDejaDeServir() throws Exception {
        cajeroEnLaBase(true);
        String t = token("juan", "clave-caja");
        cajeroEnLaBase(false);

        mvc.perform(post("/api/ventas").header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content(VENTA))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/login").with(ipNueva())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"juan\",\"contrasena\":\"clave-caja\",\"motivo\":\"retiro de $100\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error", containsString("desactivado")));
    }

    @Test
    void elNavegadorRecuerdaLaConsultaPreviaDosHoras() throws Exception {
        // Sin Access-Control-Max-Age, Chrome repite el OPTIONS cada 5 segundos (un viaje extra al servidor)
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options("/api/turnos/actual")
                        .header("Origin", "https://mi-pos.vercel.app")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Max-Age", "7200"));
    }

    @Test
    void losUsuariosSoloLosVeUnAdministrador() throws Exception {
        when(usuarioDAO.leerTodos()).thenReturn(List.of());
        mvc.perform(get("/api/usuarios")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/usuarios").header("Authorization", "Bearer " + token()))
                .andExpect(status().isOk());
    }

    @Test
    void elEstadoDeLosBackupsSoloLoVeUnAdministrador() throws Exception {
        cajeroEnLaBase(true);
        when(backupService.estado()).thenReturn(
                new com.salazarignacio.pos.service.BackupService.EstadoBackup(true, null, null, null, null, "falla", false));
        mvc.perform(get("/api/backups/estado")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/backups/estado").header("Authorization", "Bearer " + token("juan", "clave-caja")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/backups/estado").header("Authorization", "Bearer " + token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alDia").value(false));
    }

    @Test
    void laConciliacionLaVeQuienVeVentasYSoloLaCargaElAdministrador() throws Exception {
        cajeroEnLaBase(true);
        encargadaEnLaBase();
        String carga = "{\"fecha\":\"2026-12-09\",\"medio\":\"DEBITO\",\"montoReal\":1000}";
        mvc.perform(get("/api/conciliacion")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/conciliacion").header("Authorization", "Bearer " + token("juan", "clave-caja")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/conciliacion").header("Authorization", "Bearer " + token("marta", "clave-caja")))
                .andExpect(status().isOk());
        mvc.perform(put("/api/conciliacion").header("Authorization", "Bearer " + token("marta", "clave-caja"))
                        .contentType(MediaType.APPLICATION_JSON).content(carga))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/conciliacion").header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON).content(carga))
                .andExpect(status().isOk());
    }

    @Test
    void elFondoDeCajaSoloLoCambiaUnAdministrador() throws Exception {
        cajeroEnLaBase(true);
        String cajero = token("juan", "clave-caja");
        mvc.perform(get("/api/turnos/fondo").header("Authorization", "Bearer " + cajero))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/turnos/fondo").header("Authorization", "Bearer " + cajero)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fondo\":0}"))
                .andExpect(status().isForbidden());
        when(turnoService.guardarFondo(20000.0)).thenReturn(20000.0);
        mvc.perform(put("/api/turnos/fondo").header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fondo\":20000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fondo").value(20000.0));
    }

    @Test
    void laContrasenaNuncaSaleEnLaRespuesta() throws Exception {
        mvc.perform(post("/api/usuarios").header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"maria\",\"contrasena\":\"secreta1\",\"rol\":\"CAJERO\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nombre").value("maria"))
                .andExpect(jsonPath("$.contrasena").doesNotExist());
    }

    @Test
    void consultarEsPublico() throws Exception {
        when(productoService.findAll(false)).thenReturn(List.of());
        when(ventaService.hoy()).thenReturn(java.time.LocalDate.of(2026, 12, 1));
        mvc.perform(get("/api/productos/all")).andExpect(status().isOk());
    }

    @Test
    void elCatalogoCompletoSePideConCompleto() throws Exception {
        when(productoService.findAll(true)).thenReturn(List.of());
        mvc.perform(get("/api/productos/all").param("completo", "true")).andExpect(status().isOk());
        verify(productoService).findAll(true);
    }

    @Test
    void lasVentasSoloLasVeUnAdministrador() throws Exception {
        // Si un cajero viera las ventas del día sabría cuánto efectivo "debería haber" y el cierre ciego no serviría
        when(ventaService.hoy()).thenReturn(java.time.LocalDate.of(2026, 12, 1));
        mvc.perform(get("/api/ventas")).andExpect(status().isUnauthorized());
        cajeroEnLaBase(true);
        mvc.perform(get("/api/ventas").header("Authorization", "Bearer " + token("juan", "clave-caja")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/ventas").header("Authorization", "Bearer " + token()))
                .andExpect(status().isOk());
    }

    @Test
    void soloUnAdministradorAutorizaYLaAutorizacionNoEsUnaSesion() throws Exception {
        cajeroEnLaBase(true);
        // Un cajero no puede autorizar
        mvc.perform(post("/api/auth/autorizar").with(ipNueva()).header("Authorization", "Bearer " + token("juan", "clave-caja"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"juan\",\"contrasena\":\"clave-caja\",\"motivo\":\"retiro de $100\"}"))
                .andExpect(status().isForbidden());
        // Contraseña de administrador equivocada
        mvc.perform(post("/api/auth/autorizar").with(ipNueva()).header("Authorization", "Bearer " + token("juan", "clave-caja"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"admin\",\"contrasena\":\"mala\",\"motivo\":\"retiro de $100\"}"))
                .andExpect(status().isUnauthorized());
        // Administrador correcto
        String respuesta = mvc.perform(post("/api/auth/autorizar").with(ipNueva())
                        .header("Authorization", "Bearer " + token("juan", "clave-caja"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"admin\",\"contrasena\":\"" + "clave-de-prueba" + "\",\"motivo\":\"retiro de $100\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String autorizacion = json.readTree(respuesta).get("autorizacion").asText();
        // La autorización no sirve para entrar como administrador
        mvc.perform(delete("/api/productos/1").header("Authorization", "Bearer " + autorizacion))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/ventas").header("Authorization", "Bearer " + autorizacion))
                .andExpect(status().isForbidden());
    }

    @Test
    void sinAutorizacionLaVentaDevuelve409ConCodigoYLaOperacion() throws Exception {
        when(ventaService.registrar(any(), any()))
                .thenThrow(new com.salazarignacio.pos.service.AutorizacionRequeridaException(
                        "Esa autorización ya se usó. Hace falta autorización: retiro de $100.",
                        "Hace falta autorización: retiro de $100."));
        mvc.perform(post("/api/ventas").header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON).content(VENTA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("AUTORIZACION_REQUERIDA"))
                .andExpect(jsonPath("$.motivo").value("Hace falta autorización: retiro de $100."));
    }

    @Test
    void autorizarSinDecirQueOperacionEsNoSirve() throws Exception {
        cajeroEnLaBase(true);
        mvc.perform(post("/api/auth/autorizar").with(ipNueva()).header("Authorization", "Bearer " + token("juan", "clave-caja"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"admin\",\"contrasena\":\"clave-de-prueba\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void diezContrasenasMalasFrenanAEseUsuarioAunqueCambieLaIp() throws Exception {
        cajeroEnLaBase(true);
        for (int i = 0; i < 10; i++) {
            mvc.perform(post("/api/auth/login").with(ipNueva()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"usuario\":\"juan\",\"contrasena\":\"mala" + i + "\"}"))
                    .andExpect(status().isUnauthorized());
        }
        // Ni con la contraseña correcta, ni desde otra IP, hasta que pase el minuto
        mvc.perform(post("/api/auth/login").with(ipNueva()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"juan\",\"contrasena\":\"clave-caja\"}"))
                .andExpect(status().isTooManyRequests());
        // Otro usuario no queda frenado
        mvc.perform(post("/api/auth/login").with(ipNueva()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"admin\",\"contrasena\":\"clave-de-prueba\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void fueraDeFlyNoSeLeCreeAlHeaderDeIp() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").with(req -> { req.setRemoteAddr("10.250.0.9"); return req; })
                    .header("Fly-Client-IP", "1.1.1." + i).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"usuario\":\"nadie" + i + "\",\"contrasena\":\"x\"}"));
        }
        mvc.perform(post("/api/auth/login").with(req -> { req.setRemoteAddr("10.250.0.9"); return req; })
                        .header("Fly-Client-IP", "1.1.1.99").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"nadie\",\"contrasena\":\"x\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void cambiarDatosSinSesionDevuelve401() throws Exception {
        mvc.perform(post("/api/productos").contentType(MediaType.APPLICATION_JSON).content(PRODUCTO))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/productos/1")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/ventas").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unTokenFalsoNoSirve() throws Exception {
        mvc.perform(delete("/api/productos/1").header("Authorization", "Bearer no.es.un-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void conSesionSePuedeVender() throws Exception {
        when(ventaService.registrar(any(), any())).thenAnswer(inv -> {
            Venta v = inv.getArgument(0);
            v.setId(10L);
            return v;
        });

        mvc.perform(post("/api/ventas")
                        .header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON)
                        // El usuario que manda el navegador se ignora: vale el de la sesión
                        .content("{\"usuario\":\"otro\",\"items\":[{\"articulo\":\"Pan\",\"precioUnitario\":1000,\"cantidad\":1}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.usuario").value("admin"));
    }

    @Test
    void conSesionSePuedeBorrar() throws Exception {
        mvc.perform(delete("/api/productos/1").header("Authorization", "Bearer " + token()))
                .andExpect(status().isNoContent());
        // El borrado queda registrado a nombre de quien lo hizo
        verify(productoService).delete(1, "admin");
    }

    @Test
    void losClientesDeFiadoNoSonPublicos() throws Exception {
        // Nombre, teléfono y deuda de cada cliente: solo con sesión
        mvc.perform(get("/api/clientes")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/clientes/1/movimientos")).andExpect(status().isUnauthorized());
    }

    @Test
    void elControlDeStockEsSoloParaAdministradores() throws Exception {
        // Quien carga entradas o conteos podría tapar un faltante: un cajero no puede, y nada es público
        mvc.perform(get("/api/stock/movimientos")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/stock/conteos")).andExpect(status().isUnauthorized());
        cajeroEnLaBase(true);
        String t = token("juan", "clave-caja");
        mvc.perform(get("/api/stock/movimientos").header("Authorization", "Bearer " + t)).andExpect(status().isForbidden());
        mvc.perform(post("/api/stock/conteos").header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"items\":[]}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/stock/entradas").header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"items\":[]}"))
                .andExpect(status().isForbidden());

        when(stockService.hoy()).thenReturn(java.time.LocalDate.of(2026, 12, 3));
        mvc.perform(get("/api/stock/movimientos").header("Authorization", "Bearer " + token()))
                .andExpect(status().isOk());
    }

    @Test
    void loginConContrasenaIncorrecta() throws Exception {
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"admin\",\"contrasena\":\"otra\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Usuario o contraseña incorrectos"));
    }

    @Test
    void elLoginSeBloqueaDespuesDeCincoIntentos() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login")
                            .with(r -> { r.setRemoteAddr("10.0.0.99"); return r; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"usuario\":\"admin\",\"contrasena\":\"mal\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login")
                        .with(r -> { r.setRemoteAddr("10.0.0.99"); return r; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"admin\",\"contrasena\":\"clave-de-prueba\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void laIaEsPublicaPeroPasaPorElLimiteDeUso() throws Exception {
        doReturn(null).when(iaService).verificarLimite(anyBoolean(), anyString());
        doReturn(ResponseEntity.ok(Map.of("ok", true))).when(iaService).groq(any());

        mvc.perform(post("/api/ia/groq").contentType(MediaType.APPLICATION_JSON).content("{\"model\":\"m\"}"))
                .andExpect(status().isOk());
        // Sin sesión: se informa como no autenticado para aplicar el límite
        verify(iaService).verificarLimite(false, "127.0.0.1");
    }

    @Test
    void unJsonMalFormadoEs400YNo401() throws Exception {
        mvc.perform(post("/api/ia/groq").contentType(MediaType.APPLICATION_JSON).content("{roto"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void corsSoloParaLosOrigenesConfigurados() throws Exception {
        mvc.perform(options("/api/productos/1")
                        .header("Origin", "https://mi-pos.vercel.app")
                        .header("Access-Control-Request-Method", "DELETE"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://mi-pos.vercel.app"));

        mvc.perform(options("/api/productos/1")
                        .header("Origin", "https://otro-sitio.com")
                        .header("Access-Control-Request-Method", "DELETE"))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Invalid CORS request")));
    }

    @Test
    void elCajeroManejaSuCajaPeroNoVeLasDeLosDemas() throws Exception {
        cajeroEnLaBase(true);
        String t = token("juan", "clave-caja");

        // Sin caja abierta: 204
        mvc.perform(get("/api/turnos/actual").header("Authorization", "Bearer " + t))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/turnos").header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monto\":5000}"))
                .andExpect(status().isNoContent()); // el service simulado devuelve null
        verify(turnoService).abrir("juan", 5000.0);

        mvc.perform(get("/api/turnos").header("Authorization", "Bearer " + t))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/turnos/3/cierre").header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"monto\":0}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void laCajaNoEsPublica() throws Exception {
        mvc.perform(get("/api/turnos")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/turnos/actual")).andExpect(status().isUnauthorized());
    }

    @Test
    void venderSinCajaAbiertaDevuelve409ConCodigo() throws Exception {
        when(ventaService.registrar(any(), any())).thenThrow(new com.salazarignacio.pos.service.CajaCerradaException());
        mvc.perform(post("/api/ventas").header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON).content(VENTA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("CAJA_CERRADA"));
    }
}
