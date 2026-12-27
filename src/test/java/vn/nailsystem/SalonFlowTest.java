package vn.nailsystem;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import vn.nailsystem.model.QrTimeClockToken;
import vn.nailsystem.model.StaffMember;
import vn.nailsystem.repository.QrTimeClockTokenRepository;
import vn.nailsystem.repository.StaffRepository;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:nailtest;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.bootstrap.admin-email=owner@test.example",
        "app.bootstrap.admin-password=Test-Password-2026!",
        "app.photos.directory=${java.io.tmpdir}/nail-system-photo-tests"
})
class SalonFlowTest {
    @Autowired private TestRestTemplate http;
    @Autowired private QrTimeClockTokenRepository qrTokens;
    @Autowired private StaffRepository staffRepository;
    @Autowired private Clock salonClock;
    private String sessionCookie;
    private String csrfCookie;
    private String csrfToken;

    @Test
    void bilingualLanguageModuleIsPubliclyAvailable() {
        ResponseEntity<String> script = http.getForEntity("/i18n.js?v=1", String.class);
        assertThat(script.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(script.getBody()).contains("nail-system-language");
    }

    @Test
    void branchDataIsIsolatedAndStaffCannotSwitchBranches() {
        ResponseEntity<List<Map<String, Object>>> publicBranches = http.exchange("/api/branches",
                HttpMethod.GET, null, new ParameterizedTypeReference<>() {});
        assertThat(publicBranches.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(publicBranches.getBody()).hasSize(3);

        loginAsOwner();
        List<Map<String, Object>> branches = requestList("/api/branches");
        assertThat(branches).extracting(branch -> branch.get("code"))
                .containsExactly("main", "branch-2", "branch-3");
        String mainBranchId = branches.get(0).get("id").toString();
        String secondBranchId = branches.get(1).get("id").toString();

        List<Map<String, Object>> mainCustomers = requestList("/api/customers");
        Long mainCustomerId = mainCustomers.stream()
                .filter(customer -> "+1 415 555 0123".equals(customer.get("phone")))
                .map(customer -> ((Number) customer.get("id")).longValue()).findFirst().orElseThrow();
        List<Map<String, Object>> secondBranchCustomers = requestListInBranch("/api/customers", secondBranchId);
        assertThat(secondBranchCustomers.stream().map(customer -> customer.get("fullName")))
                .contains("Sample Customer · Branch 2").doesNotContain("Emily Carter");

        ResponseEntity<Map> duplicatePhone = requestInBranch("/api/customers", HttpMethod.POST,
                Map.of("name", "Cross Branch Customer", "phone", "+1 415 555 0123"), secondBranchId);
        assertThat(duplicatePhone.getStatusCode()).isEqualTo(HttpStatus.OK);
        Long secondBranchCustomerId = ((Number) duplicatePhone.getBody().get("id")).longValue();
        assertThat(secondBranchCustomerId).isNotEqualTo(mainCustomerId);
        assertThat(requestInBranch("/api/customers/" + mainCustomerId + "/history", HttpMethod.GET,
                null, secondBranchId).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        String branchServiceName = "Branch-only service";
        requestInBranch("/api/services", HttpMethod.POST, Map.of("category", "Manicure",
                "name", branchServiceName, "durationMins", 45, "price", 28, "commissionRate", .4), secondBranchId);
        assertThat(requestListInBranch("/api/services", secondBranchId).stream()
                .map(service -> service.get("name"))).contains(branchServiceName);
        assertThat(requestList("/api/services").stream().map(service -> service.get("name")))
                .doesNotContain(branchServiceName);

        Map technician = requestInBranch("/api/staff", HttpMethod.POST, Map.of(
                "name", "Branch Two Technician", "email", "branch-two-tech@test.example",
                "password", "Branch-Password-2026!", "pinCode", "7890",
                "role", "TECHNICIAN", "skills", "Manicure", "commissionRate", .4), secondBranchId).getBody();
        assertThat(technician).isNotNull();
        loginAs("branch-two-tech@test.example", "Branch-Password-2026!");
        assertThat(requestInBranch("/api/dashboard", HttpMethod.GET, null, mainBranchId).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(requestList("/api/branches")).extracting(branch -> branch.get("code"))
                .containsExactly("branch-2");
        assertThat(requestInBranch("/api/branches/" + secondBranchId + "/color", HttpMethod.PATCH,
                Map.of("color", "#112233"), secondBranchId).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void branchColorsAreEnglishDistinctAndAdminManaged() {
        loginAsOwner();
        List<Map<String, Object>> branches = requestList("/api/branches");
        assertThat(branches).extracting(branch -> branch.get("name"))
                .containsExactly("Main Branch", "Branch 2", "Branch 3");
        assertThat(branches).extracting(branch -> branch.get("color"))
                .containsExactly("#BA7D6B", "#6D8E78", "#6D7F9A");

        String secondBranchId = branches.get(1).get("id").toString();
        String thirdBranchId = branches.get(2).get("id").toString();
        ResponseEntity<Map> updated = requestInBranch("/api/branches/" + secondBranchId + "/color",
                HttpMethod.PATCH, Map.of("color", "#123abc"), secondBranchId);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().get("color")).isEqualTo("#123ABC");

        ResponseEntity<Map> duplicate = requestInBranch("/api/branches/" + thirdBranchId + "/color",
                HttpMethod.PATCH, Map.of("color", "#123ABC"), thirdBranchId);
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<Map> invalid = requestInBranch("/api/branches/" + thirdBranchId + "/color",
                HttpMethod.PATCH, Map.of("color", "blue"), thirdBranchId);
        assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void bookingCheckInAndCheckoutCompletesWithCorrectTotal() {
        assertThat(http.getForObject("/api/health", Map.class).get("status")).isEqualTo("ok");
        assertThat(http.getForEntity("/api/dashboard", Map.class).getStatusCode()).isIn(HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN);
        loginAsOwner();
        ResponseEntity<List<Map<String, Object>>> services = http.exchange("/api/services", HttpMethod.GET, null,
                new ParameterizedTypeReference<>() {});
        Map<String, Object> service = services.getBody().get(0);
        String start = LocalDate.now().plusDays(1).atTime(10, 30).toString();
        Map<String, Object> booking = Map.of("customerName", "Test Customer", "phone", "+1 415 555 0199",
                "serviceId", service.get("id"), "startTime", start, "source", "ONLINE");
        ResponseEntity<Map> created = request("/api/appointments", HttpMethod.POST, booking);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        Long appointmentId = ((Number) created.getBody().get("id")).longValue();
        Long staffId = ((Number) created.getBody().get("staffId")).longValue();
        assertThat(created.getBody().get("status")).isEqualTo("BOOKED");

        ResponseEntity<Map> duplicate = request("/api/appointments", HttpMethod.POST,
                Map.of("customerName", "Another Customer", "phone", "+1 415 555 0198",
                        "serviceId", service.get("id"), "staffId", staffId, "startTime", start));
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        Map checkedIn = request("/api/appointments/" + appointmentId + "/check-in", HttpMethod.POST, Map.of()).getBody();
        assertThat(checkedIn.get("status")).isEqualTo("WAITING");
        request("/api/appointments/" + appointmentId, HttpMethod.PATCH, Map.of("status", "IN_SERVICE"));
        Map invoice = request("/api/invoices", HttpMethod.POST, Map.of("appointmentId", appointmentId,
                "extraCharge", 5, "discount", 1, "redeemPoints", 0, "tip", 5,
                "taxRate", 0, "paymentMethod", "CASH")).getBody();
        assertThat(((Number) invoice.get("total")).doubleValue()).isEqualTo(44);
        Long customerId = ((Number) invoice.get("customerId")).longValue();
        Map history = request("/api/customers/" + customerId + "/history", HttpMethod.GET, null).getBody();
        assertThat((List<?>) history.get("visits")).hasSize(1);
        assertThat((List<?>) history.get("invoices")).hasSize(1);
        assertThat(requestList("/api/appointments?date=" + LocalDate.now().plusDays(1)))
                .isNotEmpty();
    }

    @Test
    void groupedCheckoutSplitsTenderAndAllocatesTipsExactlyOnce() {
        loginAsOwner();
        List<Map<String, Object>> services = requestList("/api/services");
        List<Map<String, Object>> staff = requestList("/api/staff");
        assertThat(services).hasSizeGreaterThanOrEqualTo(2);
        assertThat(staff).hasSizeGreaterThanOrEqualTo(2);
        Map technician = request("/api/staff", HttpMethod.POST, Map.of(
                "name", "Tip Test Technician", "email", "tip-tech@test.example",
                "password", "Tech-Password-2026!", "pinCode", "5678",
                "role", "TECHNICIAN", "skills", "Manicure", "commissionRate", .4)).getBody();
        Long firstStaff = ((Number) technician.get("id")).longValue();
        Long secondStaff = ((Number) staff.get(1).get("id")).longValue();
        LocalDate bookingDate = LocalDate.now().plusDays(7);
        Long firstAppointment = createAppointment(services.get(0), firstStaff,
                bookingDate.atTime(10, 30), "+1 415 555 0123");
        Long secondAppointment = createAppointment(services.get(1), secondStaff,
                bookingDate.atTime(13, 30), "+1 415 555 0124");

        Map invoice = request("/api/invoices", HttpMethod.POST, Map.of(
                "appointmentIds", List.of(firstAppointment, secondAppointment),
                "extraCharge", 0, "discount", 0, "redeemPoints", 0, "tip", 10,
                "tipShares", List.of(Map.of("staffId", firstStaff, "amount", 6),
                        Map.of("staffId", secondStaff, "amount", 4)),
                "taxRate", 0, "paymentMethod", "CASH",
                "paymentParts", List.of(Map.of("method", "CASH", "amount", 37),
                        Map.of("method", "GIFT_CARD", "amount", 50, "giftCardCode", "NAIL-2026")))).getBody();

        assertThat(((Number) invoice.get("total")).doubleValue()).isEqualTo(87);
        assertThat(invoice.get("customerId")).isNull();
        assertThat(invoice.get("paymentMethod")).isEqualTo("SPLIT");
        assertThat((List<?>) invoice.get("payments")).hasSize(2);
        assertThat((List<?>) invoice.get("tipAllocations")).hasSize(2);
        Map<String, Object> personalPayroll = requestList("/api/payroll").stream()
                .filter(row -> ((Number) row.get("id")).longValue() == firstStaff).findFirst().orElseThrow();
        assertThat(((Number) personalPayroll.get("serviceRevenue")).doubleValue()).isEqualTo(35);
        assertThat(((Number) personalPayroll.get("tips")).doubleValue()).isEqualTo(6);
        assertThat(((Number) personalPayroll.get("commission")).doubleValue()).isEqualTo(14);
        List<Map<String, Object>> cards = requestList("/api/gift-cards");
        assertThat(cards.stream().filter(card -> "NAIL-2026".equals(card.get("code"))).findFirst().orElseThrow().get("balance"))
                .isEqualTo(0.0);
        assertThat(request("/api/invoices", HttpMethod.POST, Map.of(
                "appointmentIds", List.of(firstAppointment, secondAppointment), "tip", 0,
                "taxRate", 0, "paymentMethod", "CASH")).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        List<Map<String, Object>> groupedAppointments = requestList("/api/appointments?date=" + bookingDate);
        Long customerId = ((Number) groupedAppointments.stream()
                .filter(appointment -> ((Number) appointment.get("id")).longValue() == firstAppointment)
                .findFirst().orElseThrow().get("customerId")).longValue();
        Map customerHistory = request("/api/customers/" + customerId + "/history", HttpMethod.GET, null).getBody();
        assertThat((List<?>) customerHistory.get("invoices")).isEmpty();
        loginAs("tip-tech@test.example", "Tech-Password-2026!");
        Map personal = request("/api/me/technician", HttpMethod.GET, null).getBody();
        assertThat(((Number) personal.get("revenue")).doubleValue()).isEqualTo(35);
        assertThat(((Number) personal.get("tips")).doubleValue()).isEqualTo(6);
        assertThat(((Number) personal.get("commission")).doubleValue()).isEqualTo(14);
    }

    @Test
    void cardTenderIsRejectedUntilAProcessorIsConfigured() {
        loginAsOwner();
        List<Map<String, Object>> services = requestList("/api/services");
        Long serviceId = ((Number) services.get(0).get("id")).longValue();
        assertThat(request("/api/invoices", HttpMethod.POST, Map.of("serviceId", serviceId,
                "extraCharge", 0, "discount", 0, "redeemPoints", 0, "tip", 0,
                "taxRate", 0, "paymentMethod", "CARD")).getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void timeClockQrIsShortLivedAndCanOnlyBeUsedOnce() throws NoSuchAlgorithmException {
        loginAsOwner();
        Long staffId = requestList("/api/staff").stream()
                .filter(member -> "TECHNICIAN".equals(member.get("role")))
                .map(member -> ((Number) member.get("id")).longValue()).findFirst().orElseThrow();
        Map qr = request("/api/staff/" + staffId + "/time-clock-qr", HttpMethod.POST, Map.of()).getBody();
        assertThat(qr.get("qrSvg").toString()).startsWith("<svg");
        assertThat(qr.get("expiresAt")).isNotNull();

        String tokenValue = "A".repeat(43);
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(tokenValue.getBytes(StandardCharsets.UTF_8)));
        QrTimeClockToken token = new QrTimeClockToken();
        token.staffId = staffId;
        token.tokenHash = hash;
        token.expiresAt = LocalDateTime.now(salonClock).plusMinutes(1);
        qrTokens.save(token);

        ResponseEntity<Map> consumed = request("/api/public/time-clock/qr", HttpMethod.POST,
                Map.of("token", tokenValue));
        assertThat(consumed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(consumed.getBody().get("clockedIn")).isEqualTo(true);
        assertThat(request("/api/public/time-clock/qr", HttpMethod.POST, Map.of("token", tokenValue))
                .getStatusCode()).isEqualTo(HttpStatus.GONE);

        String expiredValue = "B".repeat(43);
        QrTimeClockToken expired = new QrTimeClockToken();
        expired.staffId = staffId;
        expired.tokenHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(expiredValue.getBytes(StandardCharsets.UTF_8)));
        expired.expiresAt = LocalDateTime.now(salonClock).minusSeconds(1);
        qrTokens.save(expired);
        assertThat(request("/api/public/time-clock/qr", HttpMethod.POST, Map.of("token", expiredValue))
                .getStatusCode()).isEqualTo(HttpStatus.GONE);
    }

    @Test
    void qrScanEndpointAllowsAnonymousRequestsWithCsrfToken() throws NoSuchAlgorithmException {
        ResponseEntity<Map> csrf = http.getForEntity("/api/auth/csrf", Map.class);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-XSRF-TOKEN", (String) csrf.getBody().get("token"));
        headers.set(HttpHeaders.COOKIE, cookie(csrf.getHeaders(), "XSRF-TOKEN"));
        ResponseEntity<Map> expired = http.exchange("/api/public/time-clock/qr", HttpMethod.POST,
                new HttpEntity<>(Map.of("token", "invalid"), headers), Map.class);
        assertThat(expired.getStatusCode()).isEqualTo(HttpStatus.GONE);
        assertThat(expired.getBody().get("message")).isEqualTo("Mã QR đã hết hạn hoặc đã được sử dụng");

        StaffMember member = staffRepository.save(new StaffMember("Anonymous QR Scan Test", "", 0.4));
        Long staffId = member.id;
        String value = "C".repeat(43);
        QrTimeClockToken token = new QrTimeClockToken();
        token.staffId = staffId;
        token.tokenHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        token.expiresAt = LocalDateTime.now(salonClock).plusMinutes(1);
        qrTokens.save(token);

        ResponseEntity<Map> consumed = http.exchange("/api/public/time-clock/qr", HttpMethod.POST,
                new HttpEntity<>(Map.of("token", value), headers), Map.class);
        assertThat(consumed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(consumed.getBody().get("clockedIn")).isEqualTo(true);
        assertThat(http.exchange("/api/public/time-clock/qr", HttpMethod.POST,
                new HttpEntity<>(Map.of("token", value), headers), Map.class).getStatusCode())
                .isEqualTo(HttpStatus.GONE);
    }

    @Test
    void staffShiftsRestrictAvailabilityAndProtectBookedAppointments() {
        ResponseEntity<Map> anonymousSession = http.getForEntity("/api/auth/me", Map.class);
        assertThat(anonymousSession.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(anonymousSession.getBody().get("authenticated")).isEqualTo(false);

        loginAsOwner();
        List<Map<String, Object>> payroll = requestList("/api/payroll?from=" + LocalDate.now().minusDays(6)
                + "&to=" + LocalDate.now());
        assertThat(payroll).isNotEmpty();
        assertThat(payroll).allSatisfy(row -> assertThat(row).containsKey("hoursWorked"));
        assertThat(request("/api/payroll?from=" + LocalDate.now() + "&to=" + LocalDate.now().minusDays(1),
                HttpMethod.GET, null).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        Map<String, Object> service = requestList("/api/services").get(0);
        Map technician = request("/api/staff", HttpMethod.POST, Map.of(
                "name", "Shift Test Technician", "email", "shift-tech@test.example",
                "password", "Shift-Password-2026!", "pinCode", "6789",
                "role", "TECHNICIAN", "skills", service.get("category"), "commissionRate", .4)).getBody();
        Long staffId = ((Number) technician.get("id")).longValue();
        LocalDate shiftDate = LocalDate.now().plusDays(21);
        Map shift = Map.of("staffId", staffId, "shiftDate", shiftDate.toString(),
                "startTime", "09:00", "endTime", "12:00");
        ResponseEntity<Map> createdShift = request("/api/staff/shifts", HttpMethod.POST, shift);
        assertThat(createdShift.getStatusCode()).isEqualTo(HttpStatus.OK);
        Long shiftId = ((Number) createdShift.getBody().get("id")).longValue();

        List<Map<String, Object>> slots = requestList("/api/availability?date=" + shiftDate + "&serviceId=" + service.get("id"));
        assertThat(slots).noneMatch(slot -> "12:00".equals(slot.get("label")));
        assertThat(request("/api/staff/shifts", HttpMethod.POST, Map.of("staffId", staffId,
                "shiftDate", shiftDate.toString(), "startTime", "11:00", "endTime", "13:00")).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        Long appointmentId = createAppointment(service, staffId, shiftDate.atTime(10, 0), "+1 415 555 0171");
        assertThat(request("/api/staff/shifts/" + shiftId, HttpMethod.DELETE, null).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(request("/api/appointments", HttpMethod.POST, Map.of(
                "customerName", "Outside Shift Customer", "phone", "+1 415 555 0172",
                "serviceId", service.get("id"), "staffId", staffId,
                "startTime", shiftDate.atTime(12, 0).toString())).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        request("/api/appointments/" + appointmentId, HttpMethod.PATCH, Map.of("status", "CANCELLED"));
        assertThat(request("/api/staff/shifts/" + shiftId, HttpMethod.DELETE, null).getStatusCode().is2xxSuccessful()).isTrue();
    }

    @Test
    void servicePhotosAreValidatedStoredAndOnlyServedThroughAuthenticatedRoute() throws IOException {
        loginAsOwner();
        Map customer = request("/api/customers", HttpMethod.POST, Map.of(
                "name", "Photo Test Customer", "phone", "+1 415 555 0173")).getBody();
        Long customerId = ((Number) customer.get("id")).longValue();

        MultiValueMap<String, Object> invalidBody = new LinkedMultiValueMap<>();
        HttpHeaders imageHeaders = new HttpHeaders();
        imageHeaders.setContentType(MediaType.IMAGE_PNG);
        invalidBody.add("file", new HttpEntity<>(new ByteArrayResource("not an image".getBytes()) {
            @Override public String getFilename() { return "photo.png"; }
        }, imageHeaders));
        HttpHeaders headers = requestHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        ResponseEntity<Map> invalid = http.postForEntity("/api/customers/" + customerId + "/photos",
                new HttpEntity<>(invalidBody, headers), Map.class);
        assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ByteArrayOutputStream imageBytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", imageBytes);
        MultiValueMap<String, Object> validBody = new LinkedMultiValueMap<>();
        validBody.add("file", new HttpEntity<>(new ByteArrayResource(imageBytes.toByteArray()) {
            @Override public String getFilename() { return "service.png"; }
        }, imageHeaders));
        validBody.add("caption", "Mẫu màu đỏ");
        ResponseEntity<Map> uploaded = http.exchange("/api/customers/" + customerId + "/photos",
                HttpMethod.POST, new HttpEntity<>(validBody, headers), Map.class);
        assertThat(uploaded.getStatusCode()).isEqualTo(HttpStatus.OK);
        Long photoId = ((Number) uploaded.getBody().get("id")).longValue();
        assertThat(uploaded.getBody().get("caption")).isEqualTo("Mẫu màu đỏ");
        assertThat(requestList("/api/customers/" + customerId + "/photos")).hasSize(1);

        ResponseEntity<byte[]> image = http.exchange("/api/customers/" + customerId + "/photos/" + photoId + "/image",
                HttpMethod.GET, new HttpEntity<>(requestHeaders()), byte[].class);
        assertThat(image.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(image.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_PNG);
        assertThat(image.getBody()).isNotEmpty();
        assertThat(image.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");

        assertThat(request("/api/customers/" + customerId + "/photos/" + photoId, HttpMethod.DELETE, null)
                .getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(requestList("/api/customers/" + customerId + "/photos")).isEmpty();
        Files.deleteIfExists(Path.of(System.getProperty("java.io.tmpdir"), "nail-system-photo-tests"));
    }

    private Long createAppointment(Map<String, Object> service, Long staffId, LocalDateTime start, String phone) {
        ResponseEntity<Map> response = request("/api/appointments", HttpMethod.POST, Map.of(
                "customerName", "Split Payment Customer", "phone", phone,
                "serviceId", service.get("id"), "staffId", staffId,
                "startTime", start.toString(), "source", "PHONE", "requested", false));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return ((Number) response.getBody().get("id")).longValue();
    }

    private void loginAsOwner() {
        loginAs("owner@test.example", "Test-Password-2026!");
    }

    private void loginAs(String email, String password) {
        ResponseEntity<Map> csrf = http.getForEntity("/api/auth/csrf", Map.class);
        csrfToken = (String) csrf.getBody().get("token");
        csrfCookie = cookie(csrf.getHeaders(), "XSRF-TOKEN");
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-XSRF-TOKEN", csrfToken);
        headers.set(HttpHeaders.COOKIE, csrfCookie);
        ResponseEntity<Map> response = http.postForEntity("/api/auth/login",
                new HttpEntity<>(Map.of("email", email, "password", password), headers), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        sessionCookie = cookie(response.getHeaders(), "JSESSIONID");
    }

    private ResponseEntity<Map> request(String path, HttpMethod method, Object body) {
        return http.exchange(path, method, new HttpEntity<>(body, requestHeaders()), Map.class);
    }

    private ResponseEntity<Map> requestInBranch(String path, HttpMethod method, Object body, String branchId) {
        HttpHeaders headers = requestHeaders();
        headers.set("X-Branch-Id", branchId);
        return http.exchange(path, method, new HttpEntity<>(body, headers), Map.class);
    }

    private List<Map<String, Object>> requestList(String path) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(requestHeaders()),
                new ParameterizedTypeReference<List<Map<String, Object>>>() {}).getBody();
    }

    private List<Map<String, Object>> requestListInBranch(String path, String branchId) {
        HttpHeaders headers = requestHeaders();
        headers.set("X-Branch-Id", branchId);
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers),
                new ParameterizedTypeReference<List<Map<String, Object>>>() {}).getBody();
    }

    private HttpHeaders requestHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-XSRF-TOKEN", csrfToken);
        headers.set(HttpHeaders.COOKIE, sessionCookie + "; " + csrfCookie);
        return headers;
    }

    private String cookie(HttpHeaders headers, String name) {
        return headers.get(HttpHeaders.SET_COOKIE).stream().filter(value -> value.startsWith(name + "="))
                .map(value -> value.split(";", 2)[0]).findFirst().orElseThrow();
    }
}
