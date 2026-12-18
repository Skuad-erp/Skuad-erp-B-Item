package com.skuad.item.client;

import java.time.OffsetDateTime;
import java.time.ZoneId;

import com.skuad.item.domain.Item;
import com.skuad.item.global.response.ApiResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Item → Inventory 내부 API 호출 (07 게시본 IV-API-06 부품 사본 반영, FR-IT-11).
 * 서비스 토큰은 등록 이름 "inventory"(client-id item, scope inventory). 호출 실패·응답 이상은 모두 InventoryUnavailableException
 */
@Component
public class InventoryClient {

    private static final String REGISTRATION_ID = "inventory";
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final ParameterizedTypeReference<ApiResponse<ApplyResult>> APPLY_TYPE = new ParameterizedTypeReference<>() {
    };

    private final AuthorizedClientServiceOAuth2AuthorizedClientManager tokenManager;
    private final RestClient restClient;
    private final String clientId;

    public InventoryClient(ClientRegistrationRepository registrations, OAuth2AuthorizedClientService authorizedClients,
                           @Value("${spring.security.oauth2.client.registration.inventory.client-id}") String clientId,
                           @Value("${item.inventory.base-url}") String baseUrl) {
        JdkClientHttpRequestFactory requestFactory = ServiceCallSupport.requestFactory();
        this.tokenManager = ServiceCallSupport.tokenManager(registrations, authorizedClients, requestFactory);
        this.clientId = clientId;
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    /** IV-API-06 요청 본문. sourceUpdatedAt = 부품 수정 시각(서울), Inventory는 이 값이 더 최신일 때만 사본을 바꾼다 */
    record SnapshotBody(String name, String category, String unit, int defaultSafetyStock, boolean active,
                        OffsetDateTime sourceUpdatedAt) {
    }

    /** IV-API-06 응답 data. applied=false면 Inventory 사본이 같거나 더 최신이라 그대로 둠(성공) */
    record ApplyResult(String sku, Boolean applied) {
    }

    /** Inventory 호출이 실패했거나 응답을 믿을 수 없음(토큰 발급 실패, 4xx·5xx, 타임아웃, 형식 오류) */
    public static class InventoryUnavailableException extends RuntimeException {
        public InventoryUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** IV-API-06 부품 사본 반영. 같은 값을 여러 번 보내도 결과가 같다 */
    public void putSnapshot(Item item) {
        SnapshotBody body = new SnapshotBody(item.getName(), item.getCategory(), item.getUnit().name(),
                item.getSafetyStock(), item.isActive(), item.getUpdatedAt().atZone(SEOUL).toOffsetDateTime());
        try {
            ApiResponse<ApplyResult> response = restClient.put()
                    .uri("/internal/inventory/item-snapshots/{sku}", item.getSku())
                    .headers(headers -> headers.setBearerAuth(serviceToken()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(APPLY_TYPE);
            ApplyResult data = (response == null) ? null : response.data();
            if (response == null || !response.success() || response.error() != null || data == null
                    || data.applied() == null) {
                throw new InventoryUnavailableException("Inventory 사본 반영 응답이 올바르지 않습니다.", null);
            }
        } catch (InventoryUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new InventoryUnavailableException("Inventory 사본 반영 호출에 실패했습니다.", e);
        }
    }

    private String serviceToken() {
        return ServiceCallSupport.serviceToken(tokenManager, REGISTRATION_ID, clientId);
    }
}
