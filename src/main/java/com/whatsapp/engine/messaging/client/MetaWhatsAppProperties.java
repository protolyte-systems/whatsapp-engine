package com.whatsapp.engine.messaging.client;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.meta.whatsapp")
public class MetaWhatsAppProperties {

    private String baseUrl;
    private String apiVersion;
    private String webhookVerifyToken;
    private String registrationPhoneNumberId;
    private String registrationAccessToken;
    private String appId;
    private String appSecret;
    private String embeddedSignupConfigId;
    private String embeddedSignupRedirectUri;

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getApiVersion() {
        return apiVersion;
    }

    public void setApiVersion(String apiVersion) {
        this.apiVersion = apiVersion;
    }

    public String getWebhookVerifyToken() {
        return webhookVerifyToken;
    }

    public void setWebhookVerifyToken(String webhookVerifyToken) {
        this.webhookVerifyToken = webhookVerifyToken;
    }

    public String getRegistrationPhoneNumberId() { return registrationPhoneNumberId; }
    public void setRegistrationPhoneNumberId(String registrationPhoneNumberId) { this.registrationPhoneNumberId = registrationPhoneNumberId; }
    public String getRegistrationAccessToken() { return registrationAccessToken; }
    public void setRegistrationAccessToken(String registrationAccessToken) { this.registrationAccessToken = registrationAccessToken; }
    public String getAppId() { return appId; }
    public void setAppId(String appId) { this.appId = appId; }
    public String getAppSecret() { return appSecret; }
    public void setAppSecret(String appSecret) { this.appSecret = appSecret; }
    public String getEmbeddedSignupConfigId() { return embeddedSignupConfigId; }
    public void setEmbeddedSignupConfigId(String embeddedSignupConfigId) { this.embeddedSignupConfigId = embeddedSignupConfigId; }
    public String getEmbeddedSignupRedirectUri() { return embeddedSignupRedirectUri; }
    public void setEmbeddedSignupRedirectUri(String embeddedSignupRedirectUri) { this.embeddedSignupRedirectUri = embeddedSignupRedirectUri; }
}
