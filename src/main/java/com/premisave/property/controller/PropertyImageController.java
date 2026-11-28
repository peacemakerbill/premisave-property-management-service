package com.premisave.property.controller;

import com.premisave.property.dto.response.ImageResponse;
import com.premisave.property.security.AccessGuard;
import com.premisave.property.service.PropertyImageService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Pictures of properties and units.
 *
 * Adding, removing and choosing the cover belong to the manager of the property (an ADMIN or the owning HOME_OWNER).
 * Every call answers with the full, current list of pictures, first one being the cover. Reading the list needs no
 * extra call: it is part of the property and unit responses.
 *
 * Serving the files is public under /api/v1/public/property-images, so a plain image widget can load them without a
 * token. The ids are 128 random bits, so an address cannot be guessed.
 */
@RestController
@RequiredArgsConstructor
public class PropertyImageController {

    private final PropertyImageService images;
    private final AccessGuard guard;

    // ---------------------------------------------------------------- properties

    @PostMapping(value = "/api/v1/properties/{id}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<ImageResponse>> addPropertyImages(@PathVariable String id,
                                                                 @RequestParam List<MultipartFile> files) {
        guard.requirePropertyManager(id);
        return ResponseEntity.ok(images.addToProperty(id, files));
    }

    @DeleteMapping("/api/v1/properties/{id}/images/{imageId}")
    public ResponseEntity<List<ImageResponse>> removePropertyImage(@PathVariable String id, @PathVariable String imageId) {
        guard.requirePropertyManager(id);
        return ResponseEntity.ok(images.removeFromProperty(id, imageId));
    }

    @PutMapping("/api/v1/properties/{id}/images/{imageId}/cover")
    public ResponseEntity<List<ImageResponse>> makePropertyCover(@PathVariable String id, @PathVariable String imageId) {
        guard.requirePropertyManager(id);
        return ResponseEntity.ok(images.makePropertyCover(id, imageId));
    }

    // --------------------------------------------------------------------- units

    @PostMapping(value = "/api/v1/units/{id}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<ImageResponse>> addUnitImages(@PathVariable String id,
                                                             @RequestParam List<MultipartFile> files) {
        guard.requireUnitManager(id);
        return ResponseEntity.ok(images.addToUnit(id, files));
    }

    @DeleteMapping("/api/v1/units/{id}/images/{imageId}")
    public ResponseEntity<List<ImageResponse>> removeUnitImage(@PathVariable String id, @PathVariable String imageId) {
        guard.requireUnitManager(id);
        return ResponseEntity.ok(images.removeFromUnit(id, imageId));
    }

    @PutMapping("/api/v1/units/{id}/images/{imageId}/cover")
    public ResponseEntity<List<ImageResponse>> makeUnitCover(@PathVariable String id, @PathVariable String imageId) {
        guard.requireUnitManager(id);
        return ResponseEntity.ok(images.makeUnitCover(id, imageId));
    }

    // ------------------------------------------------------------------- serving

    @GetMapping("/api/v1/public/property-images/{imageId}")
    public ResponseEntity<Resource> original(@PathVariable String imageId) {
        return serve(images.resolve(imageId, false));
    }

    @GetMapping("/api/v1/public/property-images/{imageId}/thumb")
    public ResponseEntity<Resource> thumbnail(@PathVariable String imageId) {
        return serve(images.resolve(imageId, true));
    }

    private ResponseEntity<Resource> serve(Path path) {
        // A picture never changes after upload, so browsers and the app may keep it for a long time.
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable())
                .body(new FileSystemResource(path));
    }
}
