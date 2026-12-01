package com.whatsapp.engine.organization;

import com.whatsapp.engine.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;
import java.time.Instant;

@Getter
@Setter
@Entity
@Table(
        name = "organizations",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_organizations_slug", columnNames = "slug")
        }
)
public class Organization extends BaseEntity {

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 80)
    private String slug;

    @Column(nullable = false)
    private boolean active = true;

    @Enumerated(EnumType.STRING)
    @Column(name = "organization_type", nullable = false, length = 50)
    private OrganizationType organizationType = OrganizationType.OTHER;

    @Column(length = 80)
    private String whatsappBusinessAccountId;

    @Column(length = 80)
    private String whatsappPhoneNumberId;

    @Column(columnDefinition = "TEXT")
    private String whatsappAccessToken;

    @Column(name = "meta_business_id", length = 80)
    private String metaBusinessId;

    @Column(name = "whatsapp_connected_at")
    private Instant whatsappConnectedAt;
}
