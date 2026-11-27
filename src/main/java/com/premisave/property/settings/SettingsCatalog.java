package com.premisave.property.settings;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** Everything this service lets an administrator change, and which requests each feature switch stops. */
@Component
public class SettingsCatalog {

    /** A request the feature switch stops while it is off. [method] is * for any method. A path that starts with = must match exactly. */
    public record FeatureRoute(String method, String pathPrefix, String feature, String message) {
        boolean matches(String requestMethod, String path) {
            if (!"*".equals(method) && !method.equalsIgnoreCase(requestMethod)) {
                return false;
            }
            if (pathPrefix.startsWith("=")) {
                return path.equals(pathPrefix.substring(1));
            }
            return path.equals(pathPrefix) || path.startsWith(pathPrefix + "/");
        }
    }

    private final List<SettingDef> settings = List.of(
            SettingDef.url("auth-service.url", "Auth service address", "Addresses", "Where the auth service can be reached.", "AUTH_SERVICE_URL", false),
            SettingDef.url("wallet-service.url", "Wallet service address", "Addresses", "Where the wallet service can be reached.", "WALLET_SERVICE_URL", false),
            SettingDef.url("listing-service.url", "Listing service address", "Addresses", "Where the listing service can be reached.", "LISTING_SERVICE_URL", false),
            SettingDef.url("booking-service.url", "Booking service address", "Addresses", "Where the booking service can be reached.", "BOOKING_SERVICE_URL", false),
            SettingDef.url("frontend.url", "Web app address", "Addresses", "Where the web app is served.", "FRONTEND_URL", false),
            SettingDef.text("cors.allowed-origins", "Allowed web origins", "Addresses", "Websites that may call this service, separated by commas.", "CORS_ALLOWED_ORIGINS", false),
            SettingDef.text("notifications.email.from", "Notice sender address", "Notices", "The email address notices are sent from.", "NOTICE_EMAIL_FROM", false),
            SettingDef.text("notifications.email.from-name", "Notice sender name", "Notices", "The name shown on notices.", "NOTICE_EMAIL_FROM_NAME", false),
            SettingDef.text("notifications.email.support-address", "Support address on notices", "Notices", "Where tenants reply for help.", "SUPPORT_EMAIL", false),
            SettingDef.number("utility.rates.electricity", "Electricity rate per unit", "Utilities", "Used to price electricity bills.", "UTILITY_RATE_ELECTRICITY", false),
            SettingDef.number("utility.rates.water", "Water rate per unit", "Utilities", "Used to price water bills.", "UTILITY_RATE_WATER", false),
            SettingDef.flag("service-health.enabled", "Check other services", "Operations", "Check that the services this one depends on are up.", "SERVICE_HEALTH_CHECKS_ENABLED", false),
            SettingDef.flag("system.test-token-enabled", "Test token endpoint", "Operations", "Leave off in production.", "SYSTEM_TEST_TOKEN_ENABLED", false),
            SettingDef.feature("feature.rent-payments", "Rent payments", "Tenants can pay rent."),
            SettingDef.feature("feature.maintenance-requests", "Maintenance requests", "Tenants and owners can raise maintenance requests and work orders."),
            SettingDef.feature("feature.notices", "Notices", "Owners can send notices to tenants.")
    );

    private final List<FeatureRoute> routes = List.of(
            new FeatureRoute("POST", "/api/v1/rent", "feature.rent-payments", "Rent payments are switched off for now. Please try again later."),
            new FeatureRoute("POST", "/api/v1/maintenance", "feature.maintenance-requests", "Maintenance requests are switched off for now. Please try again later."),
            new FeatureRoute("POST", "/api/v1/work-orders", "feature.maintenance-requests", "Maintenance requests are switched off for now. Please try again later."),
            new FeatureRoute("POST", "/api/v1/notices", "feature.notices", "Notices are switched off for now. Please try again later.")
    );

    public List<SettingDef> all() {
        return settings;
    }

    public Optional<SettingDef> find(String key) {
        return settings.stream().filter(d -> d.key().equals(key)).findFirst();
    }

    public List<FeatureRoute> routes() {
        return routes;
    }
}
