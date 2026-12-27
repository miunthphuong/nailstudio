package vn.nailsystem.api;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.qrcode.QRCodeWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import vn.nailsystem.model.QrTimeClockToken;
import vn.nailsystem.model.StaffMember;
import vn.nailsystem.repository.QrTimeClockTokenRepository;
import vn.nailsystem.repository.StaffRepository;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class TimeClockQrController {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final StaffRepository staff;
    private final QrTimeClockTokenRepository tokens;
    private final TimeClockService timeClock;
    private final Clock clock;
    private final URI publicBaseUri;
    private final BranchContext branchContext;

    public TimeClockQrController(StaffRepository staff, QrTimeClockTokenRepository tokens,
                                 TimeClockService timeClock, Clock clock,
                                 @Value("${app.public-base-url:http://localhost:8080}") String publicBaseUrl,
                                 BranchContext branchContext) {
        this.staff = staff;
        this.tokens = tokens;
        this.timeClock = timeClock;
        this.clock = clock;
        this.branchContext = branchContext;
        this.publicBaseUri = URI.create(publicBaseUrl);
        if (!("http".equalsIgnoreCase(publicBaseUri.getScheme()) || "https".equalsIgnoreCase(publicBaseUri.getScheme()))
                || publicBaseUri.getHost() == null || publicBaseUri.getRawQuery() != null
                || publicBaseUri.getRawFragment() != null)
            throw new IllegalArgumentException("app.public-base-url must be an http(s) origin or base path without query/fragment");
    }

    @PostMapping("/staff/{staffId}/time-clock-qr")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Map<String, Object> issue(@PathVariable Long staffId) {
        StaffMember member = staff.findById(staffId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy nhân viên"));
        if (!member.active || !"TECHNICIAN".equals(member.role))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "QR chấm công chỉ cấp cho kỹ thuật viên đang hoạt động");
        LocalDateTime now = LocalDateTime.now(clock);
        tokens.deleteByStaffIdAndConsumedAtIsNullAndTenantId(member.id, branchContext.currentDataTenantId());
        tokens.deleteByExpiresAtBeforeAndTenantId(now.minusHours(1), branchContext.currentDataTenantId());

        byte[] randomBytes = new byte[32];
        RANDOM.nextBytes(randomBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        QrTimeClockToken record = new QrTimeClockToken();
        record.tenantId = branchContext.currentDataTenantId();
        record.staffId = member.id;
        record.tokenHash = hash(token);
        record.expiresAt = now.plusMinutes(2);
        tokens.save(record);

        String base = publicBaseUri.toString().replaceAll("/+$", "");
        String branchId = URLEncoder.encode(branchContext.currentBranch().id, StandardCharsets.UTF_8);
        String scanUrl = base + "/?clockToken=" + token + "&branchId=" + branchId;
        return Map.of("staffName", member.name, "expiresAt", record.expiresAt,
                "qrSvg", qrSvg(scanUrl));
    }

    @PostMapping("/public/time-clock/qr")
    @PreAuthorize("permitAll()")
    @Transactional
    public Map<String, Object> consume(@RequestBody QrClockInput input) {
        if (input.token() == null || !input.token().matches("[A-Za-z0-9_-]{43}"))
            throw expiredToken();
        QrTimeClockToken token = tokens.findActiveForUpdate(hash(input.token())).orElseThrow(this::expiredToken);
        LocalDateTime now = LocalDateTime.now(clock);
        if (!token.expiresAt.isAfter(now)) throw expiredToken();
        token.consumedAt = now;
        tokens.save(token);
        return timeClock.clockWithVerifiedQr(token.staffId);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatusException(ResponseStatusException error) {
        String message = error.getReason() == null ? "Yêu cầu chấm công không hợp lệ" : error.getReason();
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", message));
    }

    private String qrSvg(String content) {
        try {
            com.google.zxing.common.BitMatrix matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE,
                    256, 256, Map.of(EncodeHintType.MARGIN, 2));
            StringBuilder path = new StringBuilder();
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    if (matrix.get(x, y)) path.append('M').append(x).append(' ').append(y)
                            .append("h1v1h-1z");
                }
            }
            return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 256 256\" shape-rendering=\"crispEdges\">"
                    + "<rect width=\"256\" height=\"256\" fill=\"#fff\"/>"
                    + "<path d=\"" + path + "\" fill=\"#111\"/></svg>";
        } catch (WriterException error) {
            throw new IllegalStateException("Unable to encode QR time-clock URL", error);
        }
    }

    private String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is unavailable", error);
        }
    }

    private ResponseStatusException expiredToken() {
        return new ResponseStatusException(HttpStatus.GONE, "Mã QR đã hết hạn hoặc đã được sử dụng");
    }

    public record QrClockInput(String token) {}
}
