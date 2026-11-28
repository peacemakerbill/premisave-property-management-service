package com.premisave.property.service;

import com.premisave.property.config.ImageStorageProperties;
import com.premisave.property.dto.response.ImageResponse;
import com.premisave.property.entity.Property;
import com.premisave.property.entity.PropertyImage;
import com.premisave.property.entity.RentalUnit;
import com.premisave.property.exception.BadRequestException;
import com.premisave.property.exception.ResourceNotFoundException;
import com.premisave.property.exception.StorageUnavailableException;
import com.premisave.property.repository.PropertyRepository;
import com.premisave.property.repository.RentalUnitRepository;
import com.premisave.property.storage.ImageProcessor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Pictures of properties and units.
 *
 * Every upload becomes two clean JPEG files, a full size one and a thumbnail, named after a random id and never after
 * the client's file name: {root}/{first two characters of the id}/{id}.jpg and {id}_thumb.jpg. Re-encoding drops all
 * metadata, including the GPS position of the camera. The database keeps only the id, in the images list of the
 * Property or RentalUnit, and the first picture in that list is the cover.
 *
 * Who may add or remove pictures is decided by the controller (AccessGuard); this class does the work.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PropertyImageService {

    public static final Pattern FILE_ID = Pattern.compile("^[a-f0-9]{32}$");
    private static final String URL_PATH = "/api/v1/public/property-images/";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ImageStorageProperties props;
    private final PropertyRepository propertyRepository;
    private final RentalUnitRepository rentalUnitRepository;

    // ====================== PROPERTIES ======================

    public List<ImageResponse> addToProperty(String propertyId, List<MultipartFile> files) {
        Property property = findProperty(propertyId);
        List<PropertyImage> images = mutable(property.getImages());
        images.addAll(storeAll(files, images.size()));
        property.setImages(images);
        propertyRepository.save(property);
        return describe(images);
    }

    public List<ImageResponse> removeFromProperty(String propertyId, String imageId) {
        Property property = findProperty(propertyId);
        List<PropertyImage> images = mutable(property.getImages());
        takeOut(images, imageId);
        property.setImages(images);
        propertyRepository.save(property);
        deleteFiles(imageId);
        return describe(images);
    }

    public List<ImageResponse> makePropertyCover(String propertyId, String imageId) {
        Property property = findProperty(propertyId);
        List<PropertyImage> images = mutable(property.getImages());
        images.add(0, takeOut(images, imageId));
        property.setImages(images);
        propertyRepository.save(property);
        return describe(images);
    }

    // ====================== UNITS ======================

    public List<ImageResponse> addToUnit(String unitId, List<MultipartFile> files) {
        RentalUnit unit = findUnit(unitId);
        List<PropertyImage> images = mutable(unit.getImages());
        images.addAll(storeAll(files, images.size()));
        unit.setImages(images);
        rentalUnitRepository.save(unit);
        return describe(images);
    }

    public List<ImageResponse> removeFromUnit(String unitId, String imageId) {
        RentalUnit unit = findUnit(unitId);
        List<PropertyImage> images = mutable(unit.getImages());
        takeOut(images, imageId);
        unit.setImages(images);
        rentalUnitRepository.save(unit);
        deleteFiles(imageId);
        return describe(images);
    }

    public List<ImageResponse> makeUnitCover(String unitId, String imageId) {
        RentalUnit unit = findUnit(unitId);
        List<PropertyImage> images = mutable(unit.getImages());
        images.add(0, takeOut(images, imageId));
        unit.setImages(images);
        rentalUnitRepository.save(unit);
        return describe(images);
    }

    // ====================== FOR RESPONSES ======================

    public List<ImageResponse> describe(Collection<PropertyImage> images) {
        List<ImageResponse> out = new ArrayList<>();
        if (images == null) {
            return out;
        }
        for (PropertyImage image : images) {
            if (image != null && image.getId() != null) {
                out.add(new ImageResponse(image.getId(), urlFor(image.getId(), false), urlFor(image.getId(), true),
                        image.getUploadedAt()));
            }
        }
        return out;
    }

    /** Full size address of the first picture, or null when there is none. */
    public String coverUrl(Collection<PropertyImage> images) {
        String id = firstId(images);
        return id == null ? null : urlFor(id, false);
    }

    public String coverThumbUrl(Collection<PropertyImage> images) {
        String id = firstId(images);
        return id == null ? null : urlFor(id, true);
    }

    // ====================== SERVING ======================

    /** Path of a stored picture. Throws ResourceNotFoundException for an unknown id. */
    public Path resolve(String id, boolean thumb) {
        if (id == null || !FILE_ID.matcher(id).matches()) {
            throw new ResourceNotFoundException("Image not found");
        }
        Path path = pathFor(id, thumb);
        if (!Files.isRegularFile(path)) {
            throw new ResourceNotFoundException("Image not found");
        }
        return path;
    }

    // ====================== CLEAN UP ======================

    /** Removes the files behind these pictures. Never throws; a failure is logged. Used when a property or unit is deleted. */
    public void deleteAllFiles(Collection<PropertyImage> images) {
        if (images == null) {
            return;
        }
        images.forEach(image -> {
            if (image != null) {
                deleteFiles(image.getId());
            }
        });
    }

    /** Removes the files of every unit of a property. Used when the property is deleted. */
    public void deleteUnitFilesOfProperty(String propertyId) {
        rentalUnitRepository.findByPropertyId(propertyId).forEach(unit -> deleteAllFiles(unit.getImages()));
    }

    // ====================== INTERNALS ======================

    private List<PropertyImage> storeAll(List<MultipartFile> files, int alreadyThere) {
        List<MultipartFile> usable = new ArrayList<>();
        if (files != null) {
            for (MultipartFile file : files) {
                if (file != null && !file.isEmpty()) {
                    usable.add(file);
                }
            }
        }
        if (usable.isEmpty()) {
            throw new BadRequestException("Choose at least one picture to upload.");
        }
        if (alreadyThere + usable.size() > props.getMaxImagesPerRecord()) {
            throw new BadRequestException("A property or unit can have at most " + props.getMaxImagesPerRecord()
                    + " pictures. Remove some first, or upload fewer.");
        }
        List<PropertyImage> stored = new ArrayList<>();
        try {
            for (MultipartFile file : usable) {
                stored.add(store(file));
            }
        } catch (RuntimeException e) {
            // All or nothing: take back the ones already saved.
            stored.forEach(s -> deleteFiles(s.getId()));
            throw e;
        }
        return stored;
    }

    private PropertyImage store(MultipartFile file) {
        long maxBytes = props.getMaxFileSizeMb() * 1024L * 1024L;
        if (file.getSize() > maxBytes) {
            throw new BadRequestException("Each picture must be " + props.getMaxFileSizeMb() + " MB or smaller.");
        }
        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("The uploaded file could not be read.");
        }

        BufferedImage image;
        try {
            image = ImageProcessor.decode(data, props.getMaxPixels());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(e.getMessage());
        }

        String id = newId();
        List<Path> written = new ArrayList<>();
        try {
            write(id, false, ImageProcessor.limitWidth(image, props.getOriginalMaxWidth()), written);
            write(id, true, ImageProcessor.limitWidth(image, props.getThumbnailWidth()), written);
        } catch (IOException e) {
            written.forEach(this::deleteQuietly);
            log.warn("Could not write to the picture folder {}: {}", base(), e.getMessage());
            throw new StorageUnavailableException("Pictures cannot be saved right now. Please try again later.", e);
        } catch (RuntimeException e) {
            written.forEach(this::deleteQuietly);
            throw e;
        }
        return new PropertyImage(id, LocalDateTime.now());
    }

    private void write(String id, boolean thumb, BufferedImage image, List<Path> written) throws IOException {
        byte[] jpeg = ImageProcessor.toJpeg(image, props.getJpegQuality());
        Path target = pathFor(id, thumb);
        Files.createDirectories(target.getParent());
        // A temporary file in the same folder, then one atomic move: a reader never sees half a picture.
        Path temp = Files.createTempFile(target.getParent(), "upload-", ".tmp");
        try {
            Files.write(temp, jpeg);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            written.add(target);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private void deleteFiles(String id) {
        if (id == null || !FILE_ID.matcher(id).matches()) {
            return;
        }
        deleteQuietly(pathFor(id, false));
        deleteQuietly(pathFor(id, true));
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("Could not delete {}: {}", path, e.getMessage());
        }
    }

    private PropertyImage takeOut(List<PropertyImage> images, String imageId) {
        for (int i = 0; i < images.size(); i++) {
            PropertyImage image = images.get(i);
            if (image != null && image.getId() != null && image.getId().equals(imageId)) {
                return images.remove(i);
            }
        }
        throw new ResourceNotFoundException("Picture not found");
    }

    private static List<PropertyImage> mutable(List<PropertyImage> images) {
        return images == null ? new ArrayList<>() : new ArrayList<>(images);
    }

    private static String firstId(Collection<PropertyImage> images) {
        if (images == null) {
            return null;
        }
        for (PropertyImage image : images) {
            if (image != null && image.getId() != null) {
                return image.getId();
            }
        }
        return null;
    }

    private String urlFor(String id, boolean thumb) {
        return publicBase() + URL_PATH + id + (thumb ? "/thumb" : "");
    }

    private String publicBase() {
        String origin = props.getPublicBaseUrl() == null ? "" : props.getPublicBaseUrl().trim();
        return origin.endsWith("/") ? origin.substring(0, origin.length() - 1) : origin;
    }

    private Path base() {
        return Paths.get(props.getRoot()).toAbsolutePath().normalize();
    }

    private Path pathFor(String id, boolean thumb) {
        return base().resolve(id.substring(0, 2)).resolve(id + (thumb ? "_thumb" : "") + ".jpg");
    }

    private static String newId() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private Property findProperty(String id) {
        return propertyRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Property not found"));
    }

    private RentalUnit findUnit(String id) {
        return rentalUnitRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Rental unit not found"));
    }
}
