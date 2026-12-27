package vn.nailsystem.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import vn.nailsystem.model.Appointment;
import vn.nailsystem.model.Customer;
import vn.nailsystem.model.ServicePhoto;
import vn.nailsystem.repository.AppointmentRepository;
import vn.nailsystem.repository.CustomerRepository;
import vn.nailsystem.repository.ServicePhotoRepository;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/customers/{customerId}/photos")
@PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'TECHNICIAN')")
public class ServicePhotoController {
    private static final long MAX_UPLOAD_BYTES = 5L * 1024 * 1024;
    private static final long MAX_IMAGE_PIXELS = 24_000_000L;
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};

    private final CustomerRepository customers;
    private final AppointmentRepository appointments;
    private final ServicePhotoRepository photos;
    private final Clock clock;
    private final Path storageDirectory;
    private final BranchContext branchContext;

    public ServicePhotoController(CustomerRepository customers, AppointmentRepository appointments,
                                  ServicePhotoRepository photos, Clock clock,
                                  @Value("${app.photos.directory:./data/service-photos}") String storageDirectory,
                                  BranchContext branchContext) {
        this.customers = customers;
        this.appointments = appointments;
        this.photos = photos;
        this.clock = clock;
        this.storageDirectory = Path.of(storageDirectory).toAbsolutePath().normalize();
        this.branchContext = branchContext;
    }

    @GetMapping
    public List<Map<String, Object>> list(@PathVariable Long customerId) {
        requireCustomer(customerId);
        return photos.findByCustomerIdOrderByUploadedAtDesc(customerId).stream()
                .map(photo -> photoView(photo)).toList();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> upload(@PathVariable Long customerId,
                                      @RequestParam("file") MultipartFile file,
                                      @RequestParam(required = false) Long appointmentId,
                                      @RequestParam(required = false) String caption,
                                      Authentication authentication) {
        requireCustomer(customerId);
        if (file == null || file.isEmpty()) throw badRequest("Vui lòng chọn ảnh");
        if (file.getSize() > MAX_UPLOAD_BYTES) throw badRequest("Ảnh không được vượt quá 5 MB");
        if (caption != null && caption.length() > 500) throw badRequest("Mô tả ảnh tối đa 500 ký tự");

        Appointment appointment = null;
        if (appointmentId != null) {
            appointment = appointments.findById(appointmentId).orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lịch hẹn"));
            if (!Objects.equals(appointment.customerId, customerId))
                throw badRequest("Lịch hẹn không thuộc hồ sơ khách hàng này");
        }
        NormalizedImage image = normalize(file);
        String fileKey = UUID.randomUUID() + "." + image.extension();
        Path destination = storageDirectory.resolve(fileKey).normalize();
        if (!destination.getParent().equals(storageDirectory))
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Đường dẫn lưu ảnh không hợp lệ");
        try {
            Files.createDirectories(storageDirectory);
            Files.write(destination, image.bytes(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể lưu ảnh dịch vụ", error);
        }

        ServicePhoto photo = new ServicePhoto();
        photo.tenantId = branchContext.currentDataTenantId();
        photo.customerId = customerId;
        photo.appointmentId = appointment == null ? null : appointment.id;
        photo.staffId = appointment == null ? null : appointment.staffId;
        photo.fileKey = fileKey;
        photo.contentType = image.contentType();
        photo.caption = caption == null || caption.isBlank() ? null : caption.trim();
        photo.uploadedBy = authentication.getName();
        photo.uploadedAt = LocalDateTime.now(clock);
        try {
            return photoView(photos.save(photo));
        } catch (RuntimeException error) {
            try {
                Files.deleteIfExists(destination);
            } catch (IOException cleanupError) {
                error.addSuppressed(cleanupError);
            }
            throw error;
        }
    }

    @GetMapping("/{photoId}/image")
    public ResponseEntity<ByteArrayResource> image(@PathVariable Long customerId, @PathVariable Long photoId) {
        ServicePhoto photo = requirePhoto(customerId, photoId);
        Path imagePath = storageDirectory.resolve(photo.fileKey).normalize();
        if (!imagePath.getParent().equals(storageDirectory))
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Đường dẫn ảnh không hợp lệ");
        try {
            return ResponseEntity.ok().contentType(MediaType.parseMediaType(photo.contentType))
                    .cacheControl(CacheControl.noStore())
                    .header("X-Content-Type-Options", "nosniff")
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                    .body(new ByteArrayResource(Files.readAllBytes(imagePath)));
        } catch (NoSuchFileException error) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tệp ảnh", error);
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể đọc ảnh dịch vụ", error);
        }
    }

    @DeleteMapping("/{photoId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST')")
    public ResponseEntity<Void> delete(@PathVariable Long customerId, @PathVariable Long photoId) {
        ServicePhoto photo = requirePhoto(customerId, photoId);
        photos.delete(photo);
        try {
            Files.deleteIfExists(storageDirectory.resolve(photo.fileKey).normalize());
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Đã xóa metadata nhưng không thể xóa tệp ảnh", error);
        }
        return ResponseEntity.noContent().build();
    }

    private Customer requireCustomer(Long customerId) {
        return customers.findById(customerId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ khách hàng"));
    }

    private ServicePhoto requirePhoto(Long customerId, Long photoId) {
        requireCustomer(customerId);
        ServicePhoto photo = photos.findById(photoId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh dịch vụ"));
        if (!Objects.equals(photo.customerId, customerId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh dịch vụ");
        return photo;
    }

    private Map<String, Object> photoView(ServicePhoto photo) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", photo.id); view.put("customerId", photo.customerId);
        view.put("appointmentId", photo.appointmentId); view.put("staffId", photo.staffId);
        view.put("caption", photo.caption); view.put("contentType", photo.contentType);
        view.put("uploadedAt", photo.uploadedAt);
        view.put("imageUrl", "/api/customers/" + photo.customerId + "/photos/" + photo.id + "/image");
        return view;
    }

    private NormalizedImage normalize(MultipartFile file) {
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!contentType.equals("image/png") && !contentType.equals("image/jpeg"))
            throw badRequest("Chỉ chấp nhận ảnh PNG hoặc JPEG");
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể đọc ảnh đã tải lên", error);
        }
        boolean png = bytes.length >= PNG_SIGNATURE.length
                && Arrays.equals(Arrays.copyOf(bytes, PNG_SIGNATURE.length), PNG_SIGNATURE);
        boolean jpeg = bytes.length >= 3 && bytes[0] == (byte) 0xff && bytes[1] == (byte) 0xd8 && bytes[2] == (byte) 0xff;
        if (png != contentType.equals("image/png") || jpeg != contentType.equals("image/jpeg"))
            throw badRequest("Định dạng tệp không khớp với nội dung ảnh");

        String format = png ? "png" : "jpg";
        ImageInputStream imageInput;
        try {
            imageInput = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes));
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tệp tải lên không phải ảnh hợp lệ", error);
        }
        if (imageInput == null) throw badRequest("Tệp tải lên không phải ảnh hợp lệ");
        try (ImageInputStream input = imageInput) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw badRequest("Tệp tải lên không phải ảnh hợp lệ");
            ImageReader reader = readers.next();
            BufferedImage decoded;
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > 6000 || height > 6000
                        || (long) width * height > MAX_IMAGE_PIXELS)
                    throw badRequest("Kích thước ảnh vượt giới hạn 6000 × 6000 pixel");
                decoded = reader.read(0);
            } finally {
                reader.dispose();
            }
            if (decoded == null) throw badRequest("Tệp tải lên không phải ảnh hợp lệ");
            if (format.equals("jpg") && decoded.getColorModel().hasAlpha()) {
                BufferedImage rgb = new BufferedImage(decoded.getWidth(), decoded.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = rgb.createGraphics();
                graphics.setColor(Color.WHITE);
                graphics.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
                graphics.drawImage(decoded, 0, 0, null);
                graphics.dispose();
                decoded = rgb;
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            if (!ImageIO.write(decoded, format, output)) throw badRequest("Không thể chuẩn hóa ảnh");
            byte[] normalized = output.toByteArray();
            if (normalized.length > MAX_UPLOAD_BYTES) throw badRequest("Ảnh đã xử lý vượt quá 5 MB");
            return new NormalizedImage(normalized, contentType, format);
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tệp tải lên không phải ảnh hợp lệ", error);
        }
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private record NormalizedImage(byte[] bytes, String contentType, String extension) {}
}
