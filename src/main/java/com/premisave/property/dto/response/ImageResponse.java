package com.premisave.property.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** A picture of a property or unit. {@code url} is the full size picture, {@code thumbUrl} a small copy for lists. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ImageResponse {
    private String id;
    private String url;
    private String thumbUrl;
    private LocalDateTime uploadedAt;
}
