package com.skuad.item.global.config;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.skuad.item.TestcontainersConfiguration;
import com.skuad.item.global.security.JwtSigningKeys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * dev가 아닌 프로필(배포·공통 EC2 기준)의 보안 설정. 일부러 @ActiveProfiles("dev")를 붙이지 않는다.
 * User/Auth와 같은 형식의 사용자·서비스 토큰을 테스트 키로 직접 서명해서 보낸다.
 * 운영과 같은 검사 규칙에 공개키만 테스트 키로 바꾼다(@Primary JwtSigningKeys).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, SecurityConfigTest.TestKeys.class,
        SecurityConfigTest.RuleMissingController.class})
class SecurityConfigTest {

    static final String ISSUER = "http://user-auth:8080";
    static final RSAKey KEY = generateKey();
    static final RSAKey OTHER_KEY = generateKey();
    static final String LOOKUP_BODY = """
            {"skus": ["ENG-OIL-5W30-1L"]}""";

    /** 컨트롤러는 있는데 SecurityConfig에 규칙이 없는 API (이 테스트에서만 등록) */
    @RestController
    static class RuleMissingController {
        @GetMapping("/api/rule-missing")
        String ruleMissing() {
            return "열리면 안 됨";
        }
    }

    @TestConfiguration
    static class TestKeys {
        @Bean
        @Primary
        JwtSigningKeys testSigningKeys() throws JOSEException {
            var publicKey = KEY.toRSAPublicKey();
            return () -> NimbusJwtDecoder.withPublicKey(publicKey).build();
        }
    }

    @Autowired
    MockMvc mockMvc;

    // ===== 공개 경로 =====

    @Test
    void 헬스_체크는_토큰_없이도_잘못된_토큰이_붙어도_열려_있다() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/health").header(HttpHeaders.AUTHORIZATION, "Bearer broken"))
                .andExpect(status().isOk());
    }

    // ===== 내부 API: 서비스 토큰 =====

    @Test
    void 내부_API에_토큰이_없으면_401_AUTH_SERVICE_TOKEN_INVALID() throws Exception {
        mockMvc.perform(lookup())
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.error.code").value("AUTH_SERVICE_TOKEN_INVALID"))
                .andExpect(jsonPath("$.error.details").value(nullValue()));
    }

    @Test
    void 허용된_호출자는_부품_일괄_조회를_부를_수_있다() throws Exception {
        for (String caller : List.of("procurement", "sales", "inventory")) {
            mockMvc.perform(lookup().header(HttpHeaders.AUTHORIZATION, bearer(serviceToken(caller, c -> { }), KEY)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items[0].sku").value("ENG-OIL-5W30-1L"));
        }
    }

    @Test
    void 전체_목록은_inventory만_부를_수_있다() throws Exception {
        mockMvc.perform(get("/internal/items").header(HttpHeaders.AUTHORIZATION, bearer(serviceToken("inventory", c -> { }), KEY)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(42));
        for (String caller : List.of("procurement", "sales", "user-auth", "gateway", "item")) {
            mockMvc.perform(get("/internal/items").header(HttpHeaders.AUTHORIZATION, bearer(serviceToken(caller, c -> { }), KEY)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AUTH_ACCESS_DENIED"));
        }
    }

    @Test
    void 허용되지_않은_호출자는_403_AUTH_ACCESS_DENIED() throws Exception {
        for (String caller : List.of("user-auth", "gateway", "item")) {
            mockMvc.perform(lookup().header(HttpHeaders.AUTHORIZATION, bearer(serviceToken(caller, c -> { }), KEY)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AUTH_ACCESS_DENIED"));
        }
        // 목록에 없는 내부 경로도 거부
        mockMvc.perform(delete("/internal/items/lookup")
                        .header(HttpHeaders.AUTHORIZATION, bearer(serviceToken("sales", c -> { }), KEY)))
                .andExpect(status().isForbidden());
    }

    @Test
    void 잘못된_서비스_토큰은_401() throws Exception {
        expectInvalidService(serviceToken("sales", c -> c
                .issuedAt(Instant.now().minus(10, ChronoUnit.MINUTES))
                .expiresAt(Instant.now().minus(5, ChronoUnit.MINUTES))), KEY);                       // 만료
        expectInvalidService(serviceToken("sales", c -> { }), OTHER_KEY);                              // 다른 서명 키
        expectInvalidService(serviceToken("sales", c -> c.issuer(ISSUER + "/")), KEY);                 // iss 끝 / 까지 정확히
        expectInvalidService(serviceToken("sales", c -> c.audience(List.of("inventory"))
                .claim("scope", List.of("inventory"))), KEY);                                          // 다른 대상용 토큰
        expectInvalidService(serviceToken("sales", c -> c.claim("scope", List.of("inventory"))), KEY); // aud·scope 불일치
        expectInvalidService(serviceToken("sales", c -> c.subject("procurement")), KEY);               // sub ≠ client_id
        expectInvalidService(userToken("HQ_MANAGER", "HQ", "ACTIVE", c -> { }), KEY);                  // 사용자 토큰
    }

    // ===== 사용자 API: 사용자 토큰 =====

    @Test
    void 사용자_API에_토큰이_없으면_401_AUTH_ACCESS_TOKEN_INVALID() throws Exception {
        mockMvc.perform(get("/api/items"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.error.code").value("AUTH_ACCESS_TOKEN_INVALID"));
        mockMvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());
    }

    @Test
    void 조회는_ACTIVE인_모든_역할이_할_수_있다() throws Exception {
        for (String[] user : ALL_USERS) {
            JwtClaimsSet.Builder token = userToken(user[0], user[1], "ACTIVE", c -> { });
            mockMvc.perform(get("/api/items").header(HttpHeaders.AUTHORIZATION, bearer(token, KEY)))
                    .andExpect(status().isOk());
            mockMvc.perform(get("/api/items/ENG-OIL-5W30-1L").header(HttpHeaders.AUTHORIZATION, bearer(token, KEY)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.sku").value("ENG-OIL-5W30-1L"));
        }
    }

    @Test
    void 등록은_본사만_하고_지점은_403() throws Exception {
        // 빈 본문이라 인증·권한을 통과하면 400 VALIDATION_ERROR(= 권한 통과), 막히면 403. DB는 바뀌지 않는다
        for (String role : List.of("ADMIN", "HQ_MANAGER", "HQ_STAFF")) {
            create(userToken(role, "HQ", "ACTIVE", c -> { }))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
        }
        for (String role : List.of("BRANCH_MANAGER", "BRANCH_STAFF")) {
            create(userToken(role, "WH-BR-001", "ACTIVE", c -> { }))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AUTH_ACCESS_DENIED"));
        }
    }

    @Test
    void 수정_활성_전환_활성_부품_수는_본사만_하고_분류_목록은_전원() throws Exception {
        // 빈 본문: 권한을 통과하면 400(입력 검증), 막히면 403. DB는 바뀌지 않는다
        for (String[] user : ALL_USERS) {
            String bearer = bearer(userToken(user[0], user[1], "ACTIVE", c -> { }), KEY);
            boolean headquarters = "HQ".equals(user[1]);
            for (String path : List.of("/api/items/ENG-OIL-5W30-1L", "/api/items/ENG-OIL-5W30-1L/activation")) {
                ResultActions result = mockMvc.perform(patch(path).header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"));
                if (headquarters) {
                    result.andExpect(status().isBadRequest());
                } else {
                    result.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("AUTH_ACCESS_DENIED"));
                }
            }
            mockMvc.perform(get("/api/items/active-count").header(HttpHeaders.AUTHORIZATION, bearer))
                    .andExpect(headquarters ? status().isOk() : status().isForbidden());
            mockMvc.perform(get("/api/items/categories").header(HttpHeaders.AUTHORIZATION, bearer))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void 비밀번호_변경_전_PENDING은_403_AUTH_PASSWORD_CHANGE_REQUIRED() throws Exception {
        JwtClaimsSet.Builder pending = userToken("HQ_MANAGER", "HQ", "PENDING", c -> { });
        mockMvc.perform(get("/api/items").header(HttpHeaders.AUTHORIZATION, bearer(pending, KEY)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AUTH_PASSWORD_CHANGE_REQUIRED"));
        create(pending)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AUTH_PASSWORD_CHANGE_REQUIRED"));
    }

    @Test
    void 지원하지_않는_메서드는_405와_Allow_없는_경로는_404() throws Exception {
        String active = bearer(userToken("HQ_MANAGER", "HQ", "ACTIVE", c -> { }), KEY);
        mockMvc.perform(delete("/api/items").header(HttpHeaders.AUTHORIZATION, active))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, allOf(containsString("GET"), containsString("POST"))))
                .andExpect(jsonPath("$.error.code").value("REQUEST_METHOD_NOT_ALLOWED"));
        mockMvc.perform(get("/api/not-defined").header(HttpHeaders.AUTHORIZATION, active))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ENDPOINT_NOT_FOUND"));
        // 토큰이 없으면 401, 비밀번호 변경 전이면 403이 먼저다
        mockMvc.perform(delete("/api/items")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/items").header(HttpHeaders.AUTHORIZATION, bearer(userToken("HQ_MANAGER", "HQ", "PENDING", c -> { }), KEY)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AUTH_PASSWORD_CHANGE_REQUIRED"));
    }

    @Test
    void 지점_사용자도_없는_수정_경로는_404_405이고_있는_수정_API는_403() throws Exception {
        String branch = bearer(userToken("BRANCH_STAFF", "WH-BR-001", "ACTIVE", c -> { }), KEY);
        mockMvc.perform(patch("/api/items").header(HttpHeaders.AUTHORIZATION, branch))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.error.code").value("REQUEST_METHOD_NOT_ALLOWED"));
        mockMvc.perform(patch("/api/items/ENG-OIL-5W30-1L/not-defined").header(HttpHeaders.AUTHORIZATION, branch))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ENDPOINT_NOT_FOUND"));
        mockMvc.perform(patch("/api/items/ENG-OIL-5W30-1L").header(HttpHeaders.AUTHORIZATION, branch))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AUTH_ACCESS_DENIED"));
        mockMvc.perform(patch("/api/items/ENG-OIL-5W30-1L/activation").header(HttpHeaders.AUTHORIZATION, branch))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AUTH_ACCESS_DENIED"));
    }

    @Test
    void 권한_규칙을_빠뜨린_API와_api_밖의_경로는_그대로_막힌다() throws Exception {
        String active = bearer(userToken("HQ_MANAGER", "HQ", "ACTIVE", c -> { }), KEY);
        for (String path : List.of("/api/rule-missing", "/actuator/info", "/not-api")) {
            mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, active))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("AUTH_ACCESS_DENIED"));
        }
    }

    @Test
    void 잘못된_사용자_토큰은_401() throws Exception {
        expectInvalidUser(userToken("HQ_MANAGER", "HQ", "ACTIVE", c -> c
                .issuedAt(Instant.now().minus(40, ChronoUnit.MINUTES))
                .expiresAt(Instant.now().minus(10, ChronoUnit.MINUTES))), KEY);                       // 만료
        expectInvalidUser(userToken("HQ_MANAGER", "HQ", "ACTIVE", c -> { }), OTHER_KEY);              // 다른 서명 키
        expectInvalidUser(userToken("HQ_MANAGER", "HQ", "SUSPENDED", c -> { }), KEY);                 // 정지 계정
        expectInvalidUser(userToken("SUPER_USER", "HQ", "ACTIVE", c -> { }), KEY);                    // 없는 역할
        expectInvalidUser(userToken("HQ_STAFF", "WH-BR-001", "ACTIVE", c -> { }), KEY);               // 본사 역할 + 지점 소속
        expectInvalidUser(userToken("BRANCH_STAFF", "WH-BR-001", "ACTIVE",
                c -> c.claim("tenancy_type", "HQ")), KEY);                                             // 지점 역할 + 본사 유형
        expectInvalidUser(userToken("HQ_MANAGER", "HQ", "ACTIVE", c -> c.claim("name", " ")), KEY);   // 이름 공백
        expectInvalidUser(userToken("HQ_MANAGER", "HQ", "ACTIVE", c -> c.claim("sid", 0L)), KEY);     // 세션 ID 0
        expectInvalidUser(serviceToken("sales", c -> c.audience(List.of("item"))), KEY);              // 서비스 토큰
    }

    // ===== 도우미 =====

    /** {역할, 소속 코드}: 시드 사용자 기준 (지점은 강남 WH-BR-001) */
    static final String[][] ALL_USERS = {
            {"ADMIN", "HQ"}, {"HQ_MANAGER", "HQ"}, {"HQ_STAFF", "HQ"},
            {"BRANCH_MANAGER", "WH-BR-001"}, {"BRANCH_STAFF", "WH-BR-001"}};

    /** User/Auth ServiceTokenService와 같은 클레임: sub = client_id = 호출자, aud = scope = [item], 5분 */
    private static JwtClaimsSet.Builder serviceToken(String caller, Consumer<JwtClaimsSet.Builder> customize) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(ISSUER).issuedAt(now).expiresAt(now.plus(5, ChronoUnit.MINUTES))
                .subject(caller).claim("client_id", caller)
                .audience(List.of("item")).claim("scope", List.of("item"));
        customize.accept(claims);
        return claims;
    }

    /** User/Auth AccessTokenService와 같은 클레임: sub(사번)·name·role·tenancy_type·tenancy_code·status·sid, 30분 */
    private static JwtClaimsSet.Builder userToken(String role, String tenancyCode, String status,
                                                  Consumer<JwtClaimsSet.Builder> customize) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        String tenancyType = "HQ".equals(tenancyCode) ? "HQ" : "BRANCH";
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(ISSUER).issuedAt(now).expiresAt(now.plus(30, ChronoUnit.MINUTES))
                .subject("HQ001").claim("name", "테스트")
                .claim("role", role).claim("tenancy_type", tenancyType).claim("tenancy_code", tenancyCode)
                .claim("status", status).claim("sid", 1L);
        customize.accept(claims);
        return claims;
    }

    private static String bearer(JwtClaimsSet.Builder claims, RSAKey key) {
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(key.getKeyID()).build();
        return "Bearer " + encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    private static MockHttpServletRequestBuilder lookup() {
        return post("/internal/items/lookup").contentType(MediaType.APPLICATION_JSON).content(LOOKUP_BODY);
    }

    private ResultActions create(JwtClaimsSet.Builder userToken) throws Exception {
        return mockMvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON).content("{}")
                .header(HttpHeaders.AUTHORIZATION, bearer(userToken, KEY)));
    }

    private void expectInvalidService(JwtClaimsSet.Builder claims, RSAKey key) throws Exception {
        mockMvc.perform(lookup().header(HttpHeaders.AUTHORIZATION, bearer(claims, key)))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""))
                .andExpect(jsonPath("$.error.code").value("AUTH_SERVICE_TOKEN_INVALID"));
    }

    private void expectInvalidUser(JwtClaimsSet.Builder claims, RSAKey key) throws Exception {
        mockMvc.perform(get("/api/items").header(HttpHeaders.AUTHORIZATION, bearer(claims, key)))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""))
                .andExpect(jsonPath("$.error.code").value("AUTH_ACCESS_TOKEN_INVALID"));
    }

    private static RSAKey generateKey() {
        try {
            return new RSAKeyGenerator(2048).keyID(UUID.randomUUID().toString()).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }
}
