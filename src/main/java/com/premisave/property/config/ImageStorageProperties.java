package com.premisave.property.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Where property and unit pictures are kept and how they are processed. Bound from the property-images block of
 * application.yml (PROPERTY_IMAGES_* environment variables).
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "property-images")
public class ImageStorageProperties {

    /** Folder that holds the files. Use a mounted volume in production so pictures survive a redeploy. */
    private String root = "./storage/property-images";

    /** Address the app reaches this service on, used to build picture links. No trailing slash needed. */
    private String publicBaseUrl = "http://localhost:8085";

    /** Biggest accepted upload, in megabytes. */
    private int maxFileSizeMb = 8;

    /** Most pictures one property or one unit can have. */
    private int maxImagesPerRecord = 15;

    /** Pictures wider than this are scaled down. */
    private int originalMaxWidth = 1600;

    private int thumbnailWidth = 480;

    private float jpegQuality = 0.85f;

    /** Refuses pictures with more pixels than this, so a tiny file cannot unpack into gigabytes of memory. */
    private long maxPixels = 60_000_000L;
}
