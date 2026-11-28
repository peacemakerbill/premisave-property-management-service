package com.premisave.property.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * One picture of a property or a unit. Only the random id is stored here; the files themselves sit in the image
 * folder (see PropertyImageService) and the web address is built from the id when a response is made.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PropertyImage {

    /** 32 random hex characters. Never derived from the uploaded file's name. */
    private String id;

    private LocalDateTime uploadedAt;
}
