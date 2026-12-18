package com.skuad.item.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.skuad.item.client.InventoryClient.InventoryUnavailableException;
import com.skuad.item.domain.Item;
import com.skuad.item.domain.ItemUnit;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;

/**
 * InventoryClient 단위 테스트(Spring 없이). 가짜 User/Auth 토큰 주소와 가짜 Inventory를 로컬 포트에 띄운다.
 * - 토큰은 scope inventory로 받고, IV-API-06(PUT /internal/inventory/item-snapshots/{sku})에 붙인다
 * - 본문은 07 게시본 그대로(sourceUpdatedAt = 부품 수정 시각, 서울 +09:00)
 * - 실패·형식 오류 응답이면 InventoryUnavailableException(→ 보류 행에 남겨 재시도)
 */
class InventoryClientTest {

    private static final String OK = "{\"success\":true,\"data\":{\"sku\":\"ENG-OIL-5W30-1L\",\"applied\":true},\"error\":null}";

    private final List<AutoCloseable> servers = new ArrayList<>();

    @AfterEach
    void stopServers() throws Exception {
        for (AutoCloseable server : servers) {
            server.close();
        }
    }

    @Test
    void scope_inventory_토큰을_붙여_부품의_지금_값을_PUT으로_보낸다() throws Exception {
        AtomicReference<String> tokenBody = new AtomicReference<>();
        AtomicReference<String> auth = new AtomicReference<>();
        AtomicReference<String> method = new AtomicReference<>();
        AtomicReference<String> body = new AtomicReference<>();
        HttpServer server = httpServer();
        server.createContext("/internal/oauth2/token", exchange -> {
            tokenBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, 200, "{\"access_token\":\"service-token\",\"token_type\":\"Bearer\",\"expires_in\":300}");
        });
        server.createContext("/internal/inventory/item-snapshots/ENG-OIL-5W30-1L", exchange -> {
            auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            method.set(exchange.getRequestMethod());
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, 200, OK);
        });
        String base = "http://127.0.0.1:" + server.getAddress().getPort();

        client(base).putSnapshot(item());

        assertThat(tokenBody.get()).contains("grant_type=client_credentials").contains("scope=inventory");
        assertThat(auth.get()).isEqualTo("Bearer service-token");
        assertThat(method.get()).isEqualTo("PUT");
        assertThat(body.get()).isEqualTo("{\"name\":\"엔진오일 5W-30 1L\",\"category\":\"엔진/오일\",\"unit\":\"EA\","
                + "\"defaultSafetyStock\":50,\"active\":false,\"sourceUpdatedAt\":\"2026-12-17T10:00:00.123456+09:00\"}");
    }

    @Test
    void applied가_false여도_성공으로_본다() throws Exception {
        HttpServer server = fakeInventory(200,
                "{\"success\":true,\"data\":{\"sku\":\"ENG-OIL-5W30-1L\",\"applied\":false},\"error\":null}");
        String base = "http://127.0.0.1:" + server.getAddress().getPort();

        assertThatCode(() -> client(base).putSnapshot(item())).doesNotThrowAnyException();
    }

    @Test
    void 실패_응답이나_형식이_틀린_응답은_InventoryUnavailableException() throws Exception {
        AtomicReference<Integer> status = new AtomicReference<>();
        AtomicReference<String> response = new AtomicReference<>();
        HttpServer server = httpServer();
        server.createContext("/internal/oauth2/token", exchange ->
                respond(exchange, 200, "{\"access_token\":\"service-token\",\"token_type\":\"Bearer\",\"expires_in\":300}"));
        server.createContext("/internal/inventory/item-snapshots/ENG-OIL-5W30-1L", exchange ->
                respond(exchange, status.get(), response.get()));
        InventoryClient client = client("http://127.0.0.1:" + server.getAddress().getPort());

        List<Object[]> cases = List.of(
                new Object[]{400, "{\"success\":false,\"data\":null,\"error\":{\"code\":\"VALIDATION_ERROR\"}}"},
                new Object[]{503, "{\"success\":false,\"data\":null,\"error\":{\"code\":\"X\"}}"},
                new Object[]{200, "{\"success\":true,\"data\":null,\"error\":null}"},
                new Object[]{200, "{\"success\":true,\"data\":{\"sku\":\"ENG-OIL-5W30-1L\"},\"error\":null}"},
                new Object[]{200, "{\"success\":false,\"data\":{\"sku\":\"ENG-OIL-5W30-1L\",\"applied\":true},\"error\":null}"});
        for (Object[] c : cases) {
            status.set((Integer) c[0]);
            response.set((String) c[1]);
            assertThatThrownBy(() -> client.putSnapshot(item())).as((String) c[1])
                    .isInstanceOf(InventoryUnavailableException.class);
        }
    }

    @Test
    void 토큰_발급이_거절되면_InventoryUnavailableException() throws Exception {
        HttpServer server = httpServer();
        server.createContext("/internal/oauth2/token", exchange -> respond(exchange, 401, "{\"error\":\"invalid_client\"}"));
        String base = "http://127.0.0.1:" + server.getAddress().getPort();

        assertThatThrownBy(() -> client(base).putSnapshot(item())).isInstanceOf(InventoryUnavailableException.class);
    }

    /** DB 없이 만든 부품: 수정 시각은 DB가 채우는 칸이라 직접 넣는다 */
    private static Item item() throws Exception {
        Item item = Item.create("ENG-OIL-5W30-1L", "엔진오일 5W-30 1L", "엔진/오일", ItemUnit.EA, 8500, 50, null);
        item.changeActive(false);
        Field updatedAt = Item.class.getDeclaredField("updatedAt");
        updatedAt.setAccessible(true);
        updatedAt.set(item, Instant.parse("2026-12-17T01:00:00.123456Z"));
        return item;
    }

    private HttpServer fakeInventory(int status, String json) throws IOException {
        HttpServer server = httpServer();
        server.createContext("/internal/oauth2/token", exchange ->
                respond(exchange, 200, "{\"access_token\":\"service-token\",\"token_type\":\"Bearer\",\"expires_in\":300}"));
        server.createContext("/internal/inventory/item-snapshots/ENG-OIL-5W30-1L", exchange -> respond(exchange, status, json));
        return server;
    }

    private HttpServer httpServer() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.start();
        servers.add(() -> server.stop(0));
        return server;
    }

    private static InventoryClient client(String base) {
        ClientRegistration registration = ClientRegistration.withRegistrationId("inventory")
                .clientId("item").clientSecret("test-secret")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .scope("inventory").tokenUri(base + "/internal/oauth2/token")
                .build();
        InMemoryClientRegistrationRepository registrations = new InMemoryClientRegistrationRepository(registration);
        return new InventoryClient(registrations, new InMemoryOAuth2AuthorizedClientService(registrations), "item", base);
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        try (InputStream ignored = exchange.getRequestBody()) {
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        } finally {
            exchange.close();
        }
    }
}
