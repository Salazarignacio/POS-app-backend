package com.salazarignacio.pos;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.salazarignacio.pos.controller.VentaController;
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
import org.springframework.test.web.servlet.MockMvc;

/**
 * Reglas de acceso de la demo: consultar es público, cambiar datos pide token.
 * Corre la capa web real (Spring Security + controllers) con los services simulados.
 */
@WebMvcTest(
        controllers = {ProductoController.class, VentaController.class, AuthController.class, IaController.class},
        properties = {
            "app.auth.username=admin",
            "app.auth.password=clave-de-prueba",
            "app.auth.jwt-secret=clave-jwt-de-prueba-con-mas-de-32-caracteres",
            "app.cors.origins=https://*.vercel.app"
        })
@Import(SecurityConfig.class)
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

    private static final String PRODUCTO = "{\"codigo\":\"123\",\"articulo\":\"Yerba\",\"precio\":1500}";

    private String token() throws Exception {
        String respuesta = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"admin\",\"contrasena\":\"clave-de-prueba\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode cuerpo = json.readTree(respuesta);
        return cuerpo.get("token").asText();
    }

    @Test
    void consultarEsPublico() throws Exception {
        when(productoService.findAll()).thenReturn(List.of());
        when(ventaService.hoy()).thenReturn(java.time.LocalDate.of(2026, 12, 1));
        mvc.perform(get("/api/productos/all")).andExpect(status().isOk());
        mvc.perform(get("/api/ventas")).andExpect(status().isOk());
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
        when(ventaService.registrar(any())).thenAnswer(inv -> {
            Venta v = inv.getArgument(0);
            v.setId(10L);
            return v;
        });

        mvc.perform(post("/api/ventas")
                        .header("Authorization", "Bearer " + token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"articulo\":\"Pan\",\"precioUnitario\":1000,\"cantidad\":1}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(10));
    }

    @Test
    void conSesionSePuedeBorrar() throws Exception {
        mvc.perform(delete("/api/productos/1").header("Authorization", "Bearer " + token()))
                .andExpect(status().isNoContent());
        verify(productoService).delete(1);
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
}
