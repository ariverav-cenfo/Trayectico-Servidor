package com.example.trayecticoservidor.controller;

import com.example.trayecticoservidor.AbstractIntegrationTest;
import com.example.trayecticoservidor.dto.ActualizarOpcionViajeRequestDTO;
import com.example.trayecticoservidor.dto.GuardarViajeRequestDTO;
import com.example.trayecticoservidor.dto.ViajeGuardadoDTO;
import com.example.trayecticoservidor.repository.HistorialViajeRepository;
import com.example.trayecticoservidor.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;


@AutoConfigureMockMvc
class HistorialViajeIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private HistorialViajeRepository historialRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static final String TOKEN_USUARIO_A = "token-google-usuario-a";
    private static final String TOKEN_USUARIO_B = "token-google-usuario-b";
    private static final String TOKEN_INVALIDO = "token-vencido-o-invalido";

    @BeforeEach
    void setUp() {
        historialRepository.deleteAll();
        usuarioRepository.deleteAll();

        when(jwtDecoder.decode(TOKEN_USUARIO_A)).thenReturn(crearJwtGoogle("sub-user-a", "ana@ejemplo.com"));
        when(jwtDecoder.decode(TOKEN_USUARIO_B)).thenReturn(crearJwtGoogle("sub-user-b", "carlos@ejemplo.com"));
        when(jwtDecoder.decode(TOKEN_INVALIDO))
                .thenThrow(new BadJwtException("Token inválido o vencido"));
    }

    private Jwt crearJwtGoogle(String sub, String email) {
        return Jwt.withTokenValue("mock-" + sub)
                .header("alg", "RS256")
                .subject(sub)
                .claim("email", email)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
    }

    private GuardarViajeRequestDTO crearRequestEjemplo(String origin, String destination) {
        return new GuardarViajeRequestDTO(
                origin,
                destination,
                new BigDecimal("9.9333290"),
                new BigDecimal("-84.0833280"),
                new BigDecimal("9.9355430"),
                new BigDecimal("-84.0507120"),
                "direct",
                "Ruta 0002",
                "₡350.00"
        );
    }

    @Test
    void rechazaAccesoNoAutenticadoEnTodosLosEndpoints() throws Exception {
        UUID randomId = UUID.randomUUID();

        mockMvc.perform(get("/api/historial"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/historial")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(crearRequestEjemplo("San José", "San Pedro"))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/historial/{id}", randomId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ActualizarOpcionViajeRequestDTO("transfer", "Ruta 10 → Ruta 20", "₡700.00"))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/historial/{id}", randomId))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/historial"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rechazaTokenInvalidoOVencido() throws Exception {
        mockMvc.perform(get("/api/historial")
                        .header("Authorization", "Bearer " + TOKEN_INVALIDO))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registraUsuarioAlConsultarYoYGuardaYListaViajesConCoordenadas() throws Exception {
        // 1. Verificar /api/usuarios/yo crea el usuario en PostgreSQL
        mockMvc.perform(get("/api/usuarios/yo")
                        .header("Authorization", "Bearer " + TOKEN_USUARIO_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correo").value("ana@ejemplo.com"));

        assertThat(usuarioRepository.findByGoogleSub("sub-user-a")).isPresent();

        // 2. Guardar un viaje con coordenadas BigDecimal
        GuardarViajeRequestDTO request = crearRequestEjemplo("Parque Central", "UCR Rodrigo Facio");

        String responseBody = mockMvc.perform(post("/api/historial")
                        .header("Authorization", "Bearer " + TOKEN_USUARIO_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.origin").value("Parque Central"))
                .andExpect(jsonPath("$.destination").value("UCR Rodrigo Facio"))
                .andExpect(jsonPath("$.origenLat").value(9.9333290))
                .andExpect(jsonPath("$.origenLon").value(-84.0833280))
                .andExpect(jsonPath("$.destinoLat").value(9.9355430))
                .andExpect(jsonPath("$.destinoLon").value(-84.0507120))
                .andExpect(jsonPath("$.savedAt").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();

        ViajeGuardadoDTO creado = objectMapper.readValue(responseBody, ViajeGuardadoDTO.class);
        assertThat(creado.id()).isNotNull();

        // 3. Listar historial y confirmar persistencia en BD
        mockMvc.perform(get("/api/historial")
                        .header("Authorization", "Bearer " + TOKEN_USUARIO_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(creado.id().toString()))
                .andExpect(jsonPath("$[0].origenLat").value(9.9333290));
    }

    @Test
    void actualizaOpcionYEliminaViajesDelUsuarioAutenticado() throws Exception {
        String creadoJson = mockMvc.perform(post("/api/historial")
                        .header("Authorization", "Bearer " + TOKEN_USUARIO_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(crearRequestEjemplo("Heredia", "San José"))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        ViajeGuardadoDTO creado = objectMapper.readValue(creadoJson, ViajeGuardadoDTO.class);

        // Actualizar opción (direct -> transfer)
        ActualizarOpcionViajeRequestDTO updateReq =
                new ActualizarOpcionViajeRequestDTO("transfer", "Ruta 400 → Ruta 05", "₡820.00");

        mockMvc.perform(put("/api/historial/{id}", creado.id())
                        .header("Authorization", "Bearer " + TOKEN_USUARIO_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.option").value("transfer"))
                .andExpect(jsonPath("$.summary").value("Ruta 400 → Ruta 05"))
                .andExpect(jsonPath("$.price").value("₡820.00"));

        // Eliminar individualmente
        mockMvc.perform(delete("/api/historial/{id}", creado.id())
                        .header("Authorization", "Bearer " + TOKEN_USUARIO_A))
                .andExpect(status().isNoContent());

        assertThat(historialRepository.count()).isZero();
    }

    @Test
    void aislaHistorialEntreUsuariosDiferentes() throws Exception {
        // Usuario A guarda un viaje
        String creadoJson = mockMvc.perform(post("/api/historial")
                        .header("Authorization", "Bearer " + TOKEN_USUARIO_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(crearRequestEjemplo("Alajuela", "Sabana"))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        ViajeGuardadoDTO viajeUsuarioA = objectMapper.readValue(creadoJson, ViajeGuardadoDTO.class);

        // Usuario B ve su historial vacío
        mockMvc.perform(get("/api/historial")
                        .header("Authorization", "Bearer " + TOKEN_USUARIO_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Usuario B no puede modificar el viaje de Usuario A (404)
        mockMvc.perform(put("/api/historial/{id}", viajeUsuarioA.id())
                        .header("Authorization", "Bearer " + TOKEN_USUARIO_B)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ActualizarOpcionViajeRequestDTO("transfer", "Hack", "₡0"))))
                .andExpect(status().isNotFound());

        // Usuario B intenta borrar el viaje de Usuario A o limpiar su propio historial -> el de A sigue intacto
        mockMvc.perform(delete("/api/historial/{id}", viajeUsuarioA.id())
                        .header("Authorization", "Bearer " + TOKEN_USUARIO_B))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/historial")
                        .header("Authorization", "Bearer " + TOKEN_USUARIO_B))
                .andExpect(status().isNoContent());

        assertThat(historialRepository.count()).isEqualTo(1);
    }

    @Test
    void validaCamposObligatoriosEnGuardar() throws Exception {
        GuardarViajeRequestDTO invalido = new GuardarViajeRequestDTO(
                "", "", null, null, null, null, "", "", null
        );

        mockMvc.perform(post("/api/historial")
                        .header("Authorization", "Bearer " + TOKEN_USUARIO_A)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalido)))
                .andExpect(status().isBadRequest());
    }
}