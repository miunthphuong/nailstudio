package vn.nailsystem.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import vn.nailsystem.model.*;
import vn.nailsystem.repository.*;

import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api")
@PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST')")
public class SalonController {
    private final CustomerRepository customers;
    private final StaffRepository staff;
    private final SalonServiceRepository services;
    private final AppointmentRepository appointments;
    private final InvoiceRepository invoices;
    private final CampaignRepository campaigns;
    private final GiftCardRepository giftCards;
    private final ConversationRepository conversations;
    private final SalonEvents events;
    private final PasswordEncoder passwords;
    private final UserAccountRepository accounts;
    private final TimeClockService timeClock;
    private final Clock clock;
    private final InvoiceLineRepository invoiceLines;
    private final InvoicePaymentRepository invoicePayments;
    private final TipAllocationRepository tipAllocations;
    private final StaffShiftRepository staffShifts;
    private final TimeEntryRepository timeEntries;
    private final BranchContext branchContext;

    public SalonController(CustomerRepository customers, StaffRepository staff, SalonServiceRepository services,
                           AppointmentRepository appointments, InvoiceRepository invoices, CampaignRepository campaigns,
                           GiftCardRepository giftCards, ConversationRepository conversations, SalonEvents events,
                           PasswordEncoder passwords, UserAccountRepository accounts, TimeClockService timeClock, Clock clock,
                           InvoiceLineRepository invoiceLines, InvoicePaymentRepository invoicePayments, TipAllocationRepository tipAllocations,
                           StaffShiftRepository staffShifts, TimeEntryRepository timeEntries, BranchContext branchContext) {
        this.customers = customers; this.staff = staff; this.services = services; this.appointments = appointments;
        this.invoices = invoices; this.campaigns = campaigns; this.giftCards = giftCards;
        this.conversations = conversations; this.events = events;
        this.passwords = passwords; this.accounts = accounts; this.timeClock = timeClock; this.clock = clock;
        this.invoiceLines = invoiceLines; this.invoicePayments = invoicePayments; this.tipAllocations = tipAllocations;
        this.staffShifts = staffShifts; this.timeEntries = timeEntries;
        this.branchContext = branchContext;
    }

    @GetMapping("/health")
    @PreAuthorize("permitAll()")
    public Map<String, String> health() { return Map.of("status", "ok", "application", "nail-system"); }

    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPTIONIST', 'TECHNICIAN')")
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter events() { return events.subscribe(); }

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard() {
        LocalDate today = LocalDate.now(clock);
        List<Appointment> todayAppointments = appointments.findByStartTimeBetweenOrderByStartTime(today.atStartOfDay(), today.plusDays(1).atStartOfDay());
        List<Invoice> todayInvoices = invoices.findByPaidAtBetween(today.atStartOfDay(), today.plusDays(1).atStartOfDay());
        double revenue = todayInvoices.stream().mapToDouble(i -> i.total).sum();
        long waiting = todayAppointments.stream().filter(a -> "WAITING".equals(a.status)).count();
        return Map.of("revenue", revenue, "appointments", todayAppointments.size(), "waiting", waiting,
                "customers", customers.count(), "staff", staff.findAll().stream().filter(s -> s.active).count(),
                "recentAppointments", todayAppointments.stream().limit(6).map(this::appointmentView).toList());
    }

    @GetMapping("/analytics")
    public Map<String, Object> analytics(@RequestParam(defaultValue = "week") String period) {
        LocalDate today = LocalDate.now(clock);
        LocalDate from = switch (period.toLowerCase(Locale.ROOT)) {
            case "month" -> today.withDayOfMonth(1);
            case "year" -> today.withDayOfYear(1);
            default -> today.minusDays(6);
        };
        List<Invoice> data = invoices.findByPaidAtBetween(from.atStartOfDay(), today.plusDays(1).atStartOfDay());
        List<Appointment> periodAppointments = appointments.findByStartTimeBetweenOrderByStartTime(from.atStartOfDay(), today.plusDays(1).atStartOfDay());
        List<Map<String, Object>> revenueByDay = from.datesUntil(today.plusDays(1)).map(day -> {
            double total = data.stream().filter(i -> i.paidAt.toLocalDate().equals(day)).mapToDouble(i -> i.total).sum();
            return Map.<String, Object>of("date", day.toString(), "label", day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, Locale.forLanguageTag("vi")),
                    "revenue", total);
        }).toList();
        Map<String, Double> paymentMix = new LinkedHashMap<>();
        data.forEach(i -> paymentMix.merge(i.paymentMethod == null ? "OTHER" : i.paymentMethod, i.total, Double::sum));
        Map<Long, StaffMetrics> staffMetrics = staffMetrics(data, periodAppointments);
        return Map.of("period", period, "revenue", data.stream().mapToDouble(i -> i.total).sum(),
                "invoices", data.size(), "revenueByDay", revenueByDay, "paymentMix", paymentMix,
                "staffPerformance", staff.findAll().stream().map(s -> {
                    StaffMetrics metric = staffMetrics.getOrDefault(s.id, StaffMetrics.EMPTY);
                    return Map.of("name", s.name, "turns", metric.turns(), "revenue", metric.revenue(),
                            "tips", metric.tips(), "commission", metric.commission(), "requestRate", metric.requestRate());
                }).toList(),
                "aiBookings", conversations.findAll().stream().filter(c -> "BOOKED_APPOINTMENT".equals(c.actionTaken)).count(),
                "campaignConversions", campaigns.findAll().stream().mapToInt(c -> c.conversionCount).sum());
    }

    @GetMapping("/services")
    @PreAuthorize("permitAll()")
    public List<SalonService> listServices() { return services.findAll(); }

    @PostMapping("/services")
    @PreAuthorize("hasRole('ADMIN')")
    public SalonService createService(@RequestBody ServiceInput input) {
        if (input.name() == null || input.name().isBlank() || input.price() < 0 || input.durationMins() <= 0)
            throw badRequest("Tên, giá và thời lượng dịch vụ không hợp lệ");
        SalonService service = new SalonService(input.category(), input.name(), input.durationMins(), input.price());
        service.tenantId = branchContext.currentDataTenantId();
        service.commissionRate = input.commissionRate() <= 0 ? .4 : input.commissionRate();
        return services.save(service);
    }

    @GetMapping("/staff")
    public List<Map<String, Object>> listStaff() {
        LocalDate today = LocalDate.now(clock);
        List<Invoice> todayInvoices = invoices.findByPaidAtBetween(today.atStartOfDay(), today.plusDays(1).atStartOfDay());
        List<Appointment> todayAppointments = appointments.findByStartTimeBetweenOrderByStartTime(today.atStartOfDay(), today.plusDays(1).atStartOfDay());
        Map<Long, StaffMetrics> metrics = staffMetrics(todayInvoices, todayAppointments);
        return staff.findAll().stream().map(member -> staffView(member, metrics.getOrDefault(member.id, StaffMetrics.EMPTY))).toList();
    }

    @PostMapping("/staff")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Map<String, Object> createStaff(@RequestBody StaffInput input) {
        if (input.name() == null || input.name().isBlank()) throw badRequest("Tên nhân viên là bắt buộc");
        if (input.pinCode() == null || !input.pinCode().matches("\\d{4,8}")) throw badRequest("Mã PIN cần từ 4 đến 8 chữ số");
        if (input.email() == null || !input.email().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))
            throw badRequest("Email nhân viên không hợp lệ");
        if (input.password() == null || input.password().length() < 12)
            throw badRequest("Mật khẩu cần tối thiểu 12 ký tự");
        String role = input.role() == null ? "TECHNICIAN" : input.role().toUpperCase(Locale.ROOT);
        if (!Set.of("ADMIN", "RECEPTIONIST", "TECHNICIAN").contains(role)) throw badRequest("Vai trò nhân viên không hợp lệ");
        if (accounts.findByEmailIgnoreCase(input.email().trim()).isPresent()) throw badRequest("Email đã được sử dụng");
        StaffMember member = new StaffMember(input.name(), input.skills(), input.commissionRate() <= 0 ? .4 : input.commissionRate());
        member.tenantId = branchContext.currentDataTenantId();
        member.phone = input.phone(); member.role = role;
        member.pinHash = passwords.encode(input.pinCode());
        StaffMember saved = staff.save(member);
        UserAccount account = new UserAccount();
        account.email = input.email().trim().toLowerCase(Locale.ROOT);
        account.passwordHash = passwords.encode(input.password());
        account.role = role;
        account.staffId = saved.id;
        account.tenantId = branchContext.currentBranch().tenantId;
        accounts.save(account);
        return staffView(saved, StaffMetrics.EMPTY);
    }

    @GetMapping("/staff/shifts")
    public List<Map<String, Object>> listStaffShifts(@RequestParam LocalDate date) {
        return staffShifts.findByShiftDateOrderByStartTime(date).stream().map(shift -> Map.<String, Object>of(
                "id", shift.id, "staffId", shift.staffId, "staffName",
                staff.findById(shift.staffId).map(member -> member.name).orElse("Nhân viên"),
                "date", shift.shiftDate, "startTime", shift.startTime, "endTime", shift.endTime)).toList();
    }

    @PostMapping("/staff/shifts")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Map<String, Object> createStaffShift(@RequestBody StaffShiftInput input) {
        if (input.staffId() == null || input.shiftDate() == null || input.startTime() == null || input.endTime() == null)
            throw badRequest("Nhân viên, ngày và giờ bắt đầu/kết thúc là bắt buộc");
        StaffMember member = require(staff.findById(input.staffId()).orElse(null), "Không tìm thấy nhân viên");
        if (!member.active) throw badRequest("Không thể xếp ca cho nhân viên đã ngừng hoạt động");
        if (input.shiftDate().isBefore(LocalDate.now(clock))
                || input.startTime().isBefore(LocalTime.of(9, 0))
                || input.endTime().isAfter(LocalTime.of(19, 0))
                || !input.startTime().isBefore(input.endTime()))
            throw badRequest("Ca làm phải nằm trong ngày hiện tại/tương lai và khung giờ mở cửa 09:00–19:00");
        List<StaffShift> existing = staffShifts.findByStaffIdAndShiftDateOrderByStartTime(member.id, input.shiftDate());
        if (existing.stream().anyMatch(shift -> input.startTime().isBefore(shift.endTime) && input.endTime().isAfter(shift.startTime)))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ca làm bị trùng với ca đã xếp");
        StaffShift newShift = new StaffShift();
        newShift.tenantId = branchContext.currentDataTenantId();
        newShift.staffId = member.id; newShift.shiftDate = input.shiftDate();
        newShift.startTime = input.startTime(); newShift.endTime = input.endTime();
        List<StaffShift> proposed = new ArrayList<>(existing);
        proposed.add(newShift);
        if (!appointmentsCoveredByShifts(member.id, input.shiftDate(), proposed))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ca mới không bao phủ một hoặc nhiều lịch hẹn đang mở");
        StaffShift saved = staffShifts.save(newShift);
        events.publish("staff");
        return Map.of("id", saved.id, "staffId", saved.staffId, "staffName", member.name,
                "date", saved.shiftDate, "startTime", saved.startTime, "endTime", saved.endTime);
    }

    @DeleteMapping("/staff/shifts/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public void deleteStaffShift(@PathVariable Long id) {
        StaffShift shift = require(staffShifts.findById(id).orElse(null), "Không tìm thấy ca làm");
        List<StaffShift> remaining = staffShifts.findByStaffIdAndShiftDateOrderByStartTime(shift.staffId, shift.shiftDate)
                .stream().filter(existing -> !Objects.equals(existing.id, shift.id)).toList();
        if (!appointmentsCoveredByShifts(shift.staffId, shift.shiftDate, remaining))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Không thể xóa ca vì còn lịch hẹn đang mở ngoài các ca khác");
        staffShifts.delete(shift);
        events.publish("staff");
    }

    @GetMapping("/customers")
    public List<Customer> listCustomers(@RequestParam(required = false) String q) {
        String query = q == null ? "" : q.toLowerCase(Locale.ROOT);
        List<Customer> result = customers.findAll().stream()
                .filter(c -> query.isBlank() || contains(c.fullName, query) || contains(c.phone, query)).toList();
        Map<Long, Integer> completedVisits = new HashMap<>();
        appointments.findAll().stream().filter(a -> "COMPLETED".equals(a.status) && a.customerId != null)
                .forEach(a -> completedVisits.merge(a.customerId, 1, Integer::sum));
        result.forEach(customer -> customer.visits = completedVisits.getOrDefault(customer.id, 0));
        return result;
    }

    @GetMapping("/customers/{id}/history")
    public Map<String, Object> customerHistory(@PathVariable Long id) {
        Customer customer = require(customers.findById(id).orElse(null), "Không tìm thấy khách hàng");
        List<Appointment> history = appointments.findByCustomerIdOrderByStartTimeDesc(customer.id);
        Set<Long> invoiceIds = new HashSet<>();
        invoiceLines.findByCustomerId(customer.id).forEach(line -> invoiceIds.add(line.invoiceId));
        if (!history.isEmpty())
            invoices.findByAppointmentIdIn(history.stream().map(a -> a.id).toList()).forEach(invoice -> invoiceIds.add(invoice.id));
        List<Map<String, Object>> customerInvoices = invoices.findAllById(invoiceIds).stream()
                .filter(invoice -> {
                    if (Objects.equals(invoice.customerId, customer.id)) return true;
                    Set<Long> lineCustomers = invoiceLines.findByInvoiceIdOrderById(invoice.id).stream()
                            .map(line -> line.customerId).filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
                    return lineCustomers.equals(Set.of(customer.id));
                })
                .sorted(Comparator.comparing((Invoice invoice) -> invoice.paidAt).reversed())
                .map(this::invoiceView).toList();
        List<Map<String, Object>> visits = history.stream().map(appointment -> {
            Map<String, Object> view = appointmentView(appointment);
            return view;
        }).toList();
        return Map.of("customer", customer, "visits", visits, "invoices", customerInvoices);
    }

    @PostMapping("/customers")
    @PreAuthorize("permitAll()")
    public Customer createCustomer(@RequestBody CustomerInput input) {
        if (input.phone() == null || input.phone().isBlank() || input.name() == null || input.name().isBlank())
            throw badRequest("Tên và số điện thoại khách hàng là bắt buộc");
        return customers.findByPhone(input.phone().trim()).orElseGet(() -> {
            Customer c = new Customer(input.name().trim(), input.phone().trim(), 0, input.notes());
            c.tenantId = branchContext.currentDataTenantId();
            c.email = input.email(); c.birthday = input.birthday(); c.favoriteColor = input.favoriteColor();
            c.nailShape = input.nailShape(); c.preferredStaff = input.preferredStaff();
            return customers.save(c);
        });
    }

    @GetMapping("/appointments")
    public List<Map<String, Object>> listAppointments(@RequestParam(required = false) String date) {
        LocalDate day = date == null ? LocalDate.now(clock) : LocalDate.parse(date);
        return appointments.findByStartTimeBetweenOrderByStartTime(day.atStartOfDay(), day.plusDays(1).atStartOfDay())
                .stream().map(this::appointmentView).toList();
    }

    @GetMapping("/availability")
    @PreAuthorize("permitAll()")
    public List<Map<String, Object>> availability(@RequestParam String date, @RequestParam Long serviceId) {
        LocalDate day = LocalDate.parse(date);
        SalonService service = require(services.findById(serviceId).orElse(null), "Không tìm thấy dịch vụ");
        int duration = service.durationMins;
        List<Map<String, Object>> slots = new ArrayList<>();
        for (LocalDateTime start = day.atTime(9, 0); start.plusMinutes(duration).isBefore(day.atTime(19, 1)); start = start.plusMinutes(30)) {
            LocalDateTime slotStart = start;
            LocalDateTime end = slotStart.plusMinutes(duration);
            if (day.equals(LocalDate.now(clock)) && slotStart.isBefore(LocalDateTime.now(clock))) continue;
            boolean free = staff.findAll().stream().filter(s -> s.active && hasSkill(s, service.category))
                    .anyMatch(s -> isWithinShift(s.id, slotStart, end)
                            && appointments.findByStartTimeBetweenOrderByStartTime(slotStart.minusHours(12), end.plusHours(12)).stream()
                                    .noneMatch(a -> Objects.equals(a.staffId, s.id) && activeAppointment(a.status)
                                            && slotStart.isBefore(a.endTime) && end.isAfter(a.startTime)));
            if (free) slots.add(Map.of("startTime", slotStart.toString(), "label", slotStart.toLocalTime().toString()));
        }
        return slots;
    }

    @PostMapping("/appointments")
    @PreAuthorize("permitAll()")
    @Transactional
    public Map<String, Object> createAppointment(@RequestBody AppointmentInput input) {
        if (input.phone() == null || input.phone().isBlank() || input.customerName() == null || input.customerName().isBlank())
            throw badRequest("Tên và số điện thoại khách hàng là bắt buộc");
        SalonService service = require(services.findById(input.serviceId()).orElse(null), "Không tìm thấy dịch vụ");
        Customer customer = customers.findByPhone(input.phone()).orElseGet(() -> {
            Customer c = new Customer(input.customerName(), input.phone(), 0, "");
            c.tenantId = branchContext.currentDataTenantId();
            return customers.save(c);
        });
        LocalDateTime start = input.startTime() == null ? LocalDateTime.now(clock).plusMinutes(15).withSecond(0).withNano(0) : input.startTime();
        if (start.isBefore(LocalDateTime.now(clock))) throw badRequest("Không thể đặt lịch trong quá khứ");
        LocalDateTime end = start.plusMinutes(service.durationMins);
        if (start.toLocalTime().isBefore(LocalTime.of(9, 0)) || end.toLocalTime().isAfter(LocalTime.of(19, 0)))
            throw badRequest("Tiệm chỉ nhận lịch trong khung 09:00–19:00");
        if (Boolean.TRUE.equals(input.requested()) && input.staffId() == null)
            throw badRequest("Cần chọn kỹ thuật viên cho lịch hẹn được yêu cầu");
        StaffMember selected;
        if (input.staffId() == null) {
            Map<Long, Long> turnCounts = turnCountsByStaff(start.toLocalDate());
            selected = staff.findAll().stream().filter(s -> s.active && hasSkill(s, service.category))
                    .filter(s -> isStaffAvailable(s.id, start, end, null))
                    .min(Comparator.comparingLong(s -> turnCounts.getOrDefault(s.id, 0L)))
                    .orElseThrow(() -> badRequest("Không có thợ phù hợp còn trống vào khung giờ này"));
        } else {
            selected = require(staff.findById(input.staffId()).orElse(null), "Không tìm thấy thợ");
            if (!selected.active || !hasSkill(selected, service.category))
                throw badRequest("Kỹ thuật viên không hoạt động hoặc không có kỹ năng phù hợp");
            ensureStaffAvailable(selected.id, start, end, null);
        }
        Appointment a = new Appointment();
        a.tenantId = branchContext.currentDataTenantId();
        a.customerId = customer.id; a.staffId = selected.id; a.serviceId = service.id;
        a.startTime = start; a.endTime = end;
        a.requested = input.requested() == null ? input.staffId() != null : input.requested();
        a.source = input.source() == null ? "ONLINE" : input.source();
        a.groupName = input.groupName(); a.status = "BOOKED";
        Map<String, Object> view = appointmentView(appointments.save(a));
        events.publish("appointments");
        return view;
    }

    @PatchMapping("/appointments/{id}")
    @Transactional
    public Map<String, Object> updateAppointment(@PathVariable Long id, @RequestBody AppointmentUpdate update) {
        Appointment a = require(appointments.findById(id).orElse(null), "Không tìm thấy lịch hẹn");
        if (update.status() != null) {
            if (!Set.of("BOOKED", "WAITING", "IN_SERVICE", "COMPLETED", "NO_SHOW", "CANCELLED").contains(update.status()))
                throw badRequest("Trạng thái lịch hẹn không hợp lệ");
            a.status = update.status();
            if ("WAITING".equals(a.status)) {
                if (a.checkedInAt == null) a.checkedInAt = LocalDateTime.now(clock);
                if (a.staffId == null) a.staffId = nextStaff().id;
            }
        }
        if (update.startTime() != null || update.staffId() != null) {
            LocalDateTime newStart = update.startTime() == null ? a.startTime : update.startTime();
            StaffMember newStaff = update.staffId() == null ? require(staff.findById(a.staffId).orElse(null), "Không tìm thấy thợ")
                    : require(staff.findById(update.staffId()).orElse(null), "Không tìm thấy thợ");
            long duration = Duration.between(a.startTime, a.endTime).toMinutes();
            ensureStaffAvailable(newStaff.id, newStart, newStart.plusMinutes(duration), a.id);
            a.startTime = newStart; a.endTime = newStart.plusMinutes(duration); a.staffId = newStaff.id;
        }
        Map<String, Object> view = appointmentView(appointments.save(a));
        events.publish("appointments");
        return view;
    }

    @PostMapping("/appointments/{id}/check-in")
    @Transactional
    public Map<String, Object> checkIn(@PathVariable Long id) {
        Appointment a = require(appointments.findById(id).orElse(null), "Không tìm thấy lịch hẹn");
        if ("CANCELLED".equals(a.status) || "COMPLETED".equals(a.status)) throw badRequest("Lịch hẹn không thể check-in");
        if (a.staffId == null) a.staffId = nextStaff().id;
        a.status = "WAITING";
        if (a.checkedInAt == null) a.checkedInAt = LocalDateTime.now(clock);
        Map<String, Object> view = appointmentView(appointments.save(a));
        events.publish("appointments");
        return view;
    }

    @PostMapping("/public/check-in")
    @PreAuthorize("permitAll()")
    @Transactional
    public Map<String, Object> kioskCheckIn(@RequestBody KioskCheckInInput input) {
        if (input.appointmentId() == null || input.phone() == null || input.phone().isBlank())
            throw badRequest("Vui lòng nhập mã lịch hẹn và số điện thoại");
        Appointment appointment = require(appointments.findById(input.appointmentId()).orElse(null), "Không tìm thấy lịch hẹn");
        Customer customer = require(customers.findById(appointment.customerId).orElse(null), "Không tìm thấy lịch hẹn");
        if (!digits(customer.phone).equals(digits(input.phone()))) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lịch hẹn");
        if ("CANCELLED".equals(appointment.status) || "COMPLETED".equals(appointment.status))
            throw badRequest("Lịch hẹn này không thể check-in");
        if (appointment.staffId == null) appointment.staffId = nextStaff().id;
        appointment.status = "WAITING";
        if (appointment.checkedInAt == null) appointment.checkedInAt = LocalDateTime.now(clock);
        appointments.save(appointment);
        events.publish("appointments");
        return Map.of("appointmentId", appointment.id, "status", "WAITING",
                "message", "Check-in thành công. Vui lòng chờ nhân viên gọi lượt.");
    }

    @GetMapping("/turn-board")
    public List<Map<String, Object>> turnBoard() {
        return appointments.findByStartTimeBetweenOrderByStartTime(LocalDate.now(clock).atStartOfDay(), LocalDate.now(clock).plusDays(1).atStartOfDay())
                .stream().filter(a -> "WAITING".equals(a.status) || "IN_SERVICE".equals(a.status))
                .sorted(Comparator.comparing((Appointment a) -> a.checkedInAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(a -> a.startTime))
                .map(this::appointmentView).toList();
    }

    @GetMapping("/invoices")
    public List<Map<String, Object>> listInvoices() {
        return invoices.findAll().stream().sorted(Comparator.comparing((Invoice i) -> i.paidAt).reversed()).limit(100)
                .map(this::invoiceView).toList();
    }

    @GetMapping("/invoices/{id}")
    public Map<String, Object> getInvoice(@PathVariable Long id) {
        return invoiceView(require(invoices.findById(id).orElse(null), "Không tìm thấy hóa đơn"));
    }

    @PostMapping("/invoices")
    @Transactional
    public Map<String, Object> payInvoice(@RequestBody PaymentInput input) {
        List<Long> requestedAppointmentIds = new ArrayList<>();
        if (input.appointmentIds() != null) requestedAppointmentIds.addAll(input.appointmentIds());
        if (input.appointmentId() != null && !requestedAppointmentIds.contains(input.appointmentId()))
            requestedAppointmentIds.add(input.appointmentId());
        if (requestedAppointmentIds.stream().anyMatch(Objects::isNull)
                || requestedAppointmentIds.stream().distinct().count() != requestedAppointmentIds.size())
            throw badRequest("Danh sách lịch hẹn không hợp lệ");
        List<Appointment> ticket = requestedAppointmentIds.isEmpty() ? List.of()
                : appointments.findAllById(requestedAppointmentIds);
        if (ticket.size() != requestedAppointmentIds.size()) throw badRequest("Một hoặc nhiều lịch hẹn không tồn tại");
        if (ticket.stream().anyMatch(a -> a.status == null || Set.of("COMPLETED", "CANCELLED", "NO_SHOW").contains(a.status)))
            throw badRequest("Không thể thanh toán lịch đã hoàn tất hoặc đã hủy");
        if (!ticket.isEmpty() && (!invoices.findByAppointmentIdIn(requestedAppointmentIds).isEmpty()
                || !invoiceLines.findByAppointmentIdIn(requestedAppointmentIds).isEmpty()))
            throw badRequest("Một hoặc nhiều lịch hẹn đã được thanh toán");

        List<Customer> ticketCustomers = ticket.stream().map(a -> a.customerId == null ? null : customers.findById(a.customerId).orElse(null))
                .filter(Objects::nonNull).distinct().toList();
        boolean oneCustomer = ticketCustomers.stream().map(c -> c.id).distinct().count() <= 1;
        if (ticket.size() > 1 && !oneCustomer && input.redeemPoints() > 0)
            throw badRequest("Điểm loyalty chỉ được đổi khi gộp lịch cùng một khách hàng");
        Customer customer = input.customerId() == null
                ? oneCustomer && !ticketCustomers.isEmpty() ? ticketCustomers.get(0) : null
                : require(customers.findById(input.customerId()).orElse(null), "Không tìm thấy khách hàng");
        if (customer != null && !ticket.isEmpty()
                && ticket.stream().noneMatch(appointment -> Objects.equals(appointment.customerId, customer.id)))
            throw badRequest("Khách hàng không thuộc các lịch hẹn đã chọn");
        List<ServiceLine> lines = new ArrayList<>();
        if (!ticket.isEmpty()) {
            for (Appointment appointment : ticket) {
                SalonService service = require(services.findById(appointment.serviceId).orElse(null), "Không tìm thấy dịch vụ");
                Customer lineCustomer = appointment.customerId == null ? null : customers.findById(appointment.customerId).orElse(null);
                lines.add(new ServiceLine(appointment, service, appointment.staffId, lineCustomer, roundMoney(service.price)));
            }
        } else {
            if (input.serviceId() == null) throw badRequest("Vui lòng chọn dịch vụ cho hóa đơn walk-in");
            SalonService service = require(services.findById(input.serviceId()).orElse(null), "Không tìm thấy dịch vụ");
            lines.add(new ServiceLine(null, service, input.staffId(), customer, roundMoney(service.price)));
        }
        if (!Double.isFinite(input.extraCharge()) || !Double.isFinite(input.discount()) || !Double.isFinite(input.tip())
                || !Double.isFinite(input.taxRate()) || input.extraCharge() < 0 || input.discount() < 0
                || input.tip() < 0 || input.taxRate() < 0 || input.taxRate() > 1)
            throw badRequest("Tiền phụ phí/giảm giá/tip/thuế không hợp lệ");
        double serviceSubtotal = lines.stream().mapToDouble(ServiceLine::amount).sum();
        double subtotal = roundMoney(serviceSubtotal + input.extraCharge());
        if (input.redeemPoints() < 0 || (input.redeemPoints() > 0 && customer == null))
            throw badRequest("Điểm loyalty chỉ được sử dụng bởi khách hàng hợp lệ");
        double pointsDiscount = Math.max(0, input.redeemPoints()) * 0.10;
        if (customer != null && input.redeemPoints() > customer.loyaltyPoints) throw badRequest("Khách không đủ điểm loyalty");
        double manualDiscount = roundMoney(Math.min(subtotal, input.discount()));
        if (pointsDiscount > subtotal - manualDiscount) throw badRequest("Số điểm đổi vượt số tiền còn lại trên hóa đơn");
        double discount = roundMoney(manualDiscount + pointsDiscount);
        double tax = roundMoney(Math.max(0, (subtotal - discount) * input.taxRate()));
        double tip = roundMoney(input.tip());
        double total = roundMoney(subtotal - discount + tax + tip);
        List<PaymentPartInput> tender;
        if (input.paymentParts() == null || input.paymentParts().isEmpty()) {
            tender = List.of(new PaymentPartInput(input.paymentMethod() == null ? "CASH" : input.paymentMethod(), total, input.giftCardCode()));
        } else {
            if (input.paymentParts().stream().anyMatch(Objects::isNull))
                throw badRequest("Danh sách phương thức thanh toán không hợp lệ");
            tender = input.paymentParts().stream().map(part -> new PaymentPartInput(part.method(),
                    Double.isFinite(part.amount()) ? roundMoney(part.amount()) : part.amount(), part.giftCardCode())).toList();
        }
        double tenderTotal = tender.stream().mapToDouble(p -> roundMoney(p.amount())).sum();
        if (tender.stream().anyMatch(p -> p.method() == null || !Double.isFinite(p.amount()) || p.amount() <= 0)
                || roundMoney(tenderTotal) != total)
            throw badRequest("Tổng các phương thức thanh toán phải đúng bằng tổng hóa đơn");
        for (PaymentPartInput payment : tender) {
            if (!Set.of("CASH", "GIFT_CARD").contains(payment.method()))
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Cổng thanh toán chưa được cấu hình; chỉ hỗ trợ tiền mặt và Gift Card");
        }
        List<Double> lineTips = allocateLineTips(lines, tip, input.tipShares());
        Map<Long, Double> staffTips = new HashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).staffId() != null) staffTips.merge(lines.get(i).staffId(), lineTips.get(i), (x, y) -> roundMoney(x + y));
        }
        double serviceDiscount = Math.min(discount, serviceSubtotal);
        List<Double> lineDiscounts = allocateMoney(serviceDiscount, lines.stream().map(ServiceLine::amount).toList());
        Invoice invoice = new Invoice();
        invoice.tenantId = branchContext.currentDataTenantId();
        invoice.appointmentId = ticket.isEmpty() ? null : ticket.get(0).id;
        invoice.customerId = customer == null || !oneCustomer ? null : customer.id;
        invoice.subtotal = subtotal; invoice.discount = discount; invoice.tax = tax;
        invoice.tipAmount = tip; invoice.total = total;
        invoice.paymentMethod = tender.size() == 1 ? tender.get(0).method() : "SPLIT";
        invoice.serviceSummary = lines.stream().map(line -> line.service().name).distinct().reduce((x, y) -> x + ", " + y).orElse("Dịch vụ")
                + (input.extraCharge() > 0 ? " + phụ phí" : "");
        invoice.paidAt = LocalDateTime.now(clock);
        Invoice saved = invoices.save(invoice);

        for (int index = 0; index < lines.size(); index++) {
            ServiceLine line = lines.get(index);
            double lineDiscount = lineDiscounts.get(index);
            double netAmount = roundMoney(line.amount() - lineDiscount);
            double lineTip = lineTips.get(index);
            InvoiceLine entity = new InvoiceLine();
            entity.tenantId = branchContext.currentDataTenantId();
            entity.invoiceId = saved.id; entity.appointmentId = line.appointment() == null ? null : line.appointment().id;
            entity.customerId = line.customer() == null ? null : line.customer().id;
            entity.serviceId = line.service().id; entity.staffId = line.staffId();
            entity.amount = netAmount; entity.tipAmount = lineTip;
            entity.commissionAmount = roundMoney(netAmount * line.service().commissionRate);
            invoiceLines.save(entity);
        }
        staffTips.forEach((staffId, amount) -> {
            if (staffId == null || amount <= 0) return;
            TipAllocation allocation = new TipAllocation(); allocation.invoiceId = saved.id; allocation.staffId = staffId; allocation.amount = amount;
            allocation.tenantId = branchContext.currentDataTenantId();
            tipAllocations.save(allocation);
        });
        for (PaymentPartInput payment : tender) {
            InvoicePayment part = new InvoicePayment();
            part.tenantId = branchContext.currentDataTenantId();
            part.invoiceId = saved.id; part.paymentMethod = payment.method(); part.amount = roundMoney(payment.amount());
            part.giftCardCode = payment.method().equals("GIFT_CARD") ? payment.giftCardCode() : null;
            if ("GIFT_CARD".equals(payment.method())) {
                GiftCard card = payment.giftCardCode() == null ? null : giftCards.findByCodeIgnoreCaseForUpdate(payment.giftCardCode()).orElse(null);
                if (card == null || !card.active || card.balance < part.amount) throw badRequest("Gift Card không hợp lệ hoặc số dư không đủ");
                card.balance = roundMoney(card.balance - part.amount);
                if (card.balance == 0) card.active = false;
                giftCards.save(card);
            }
            invoicePayments.save(part);
        }
        if (customer != null && input.redeemPoints() > 0) {
            customer.loyaltyPoints -= input.redeemPoints();
            customers.save(customer);
        }
        for (Appointment appointment : ticket) {
            appointment.status = "COMPLETED"; appointments.save(appointment);
        }
        Map<Long, Double> revenueByStaff = new HashMap<>();
        for (InvoiceLine line : invoiceLines.findByInvoiceIdOrderById(saved.id)) {
            if (line.staffId != null) revenueByStaff.merge(line.staffId, line.amount, Double::sum);
        }
        revenueByStaff.forEach((staffId, revenue) -> staff.findById(staffId).ifPresent(member -> {
            long completedTurns = ticket.stream().filter(a -> Objects.equals(a.staffId, staffId) && !a.requested).count();
            if (ticket.isEmpty()) completedTurns = 1;
            member.turnsToday += (int) completedTurns;
            member.revenueToday = roundMoney(member.revenueToday + revenue);
            member.tipsToday = roundMoney(member.tipsToday + staffTips.getOrDefault(staffId, 0d));
            staff.save(member);
        }));
        Map<Long, Double> eligibleSpend = new HashMap<>();
        invoiceLines.findByInvoiceIdOrderById(saved.id).forEach(line -> {
            if (line.customerId != null) eligibleSpend.merge(line.customerId, line.amount, Double::sum);
        });
        eligibleSpend.forEach((customerId, spend) -> customers.findById(customerId).ifPresent(owner -> {
            owner.loyaltyPoints += (int) Math.floor(roundMoney(spend) / 10);
            customers.save(owner);
        }));
        events.publish("payments");
        return invoiceView(saved);
    }

    @PostMapping("/time-clock")
    @Transactional
    public Map<String, Object> timeClock(@RequestBody ClockInput input) {
        return timeClock.clock(input);
    }

    @GetMapping("/payroll")
    public List<Map<String, Object>> payroll(@RequestParam(required = false) LocalDate from,
                                             @RequestParam(required = false) LocalDate to) {
        LocalDate today = LocalDate.now(clock);
        LocalDate start = from == null ? today : from;
        LocalDate end = to == null ? today : to;
        if (end.isBefore(start) || java.time.temporal.ChronoUnit.DAYS.between(start, end) > 366)
            throw badRequest("Khoảng kỳ lương không hợp lệ (tối đa 367 ngày)");
        LocalDateTime startAt = start.atStartOfDay();
        LocalDateTime endExclusive = end.plusDays(1).atStartOfDay();
        List<Invoice> paidInvoices = invoices.findByPaidAtGreaterThanEqualAndPaidAtLessThan(startAt, endExclusive);
        List<Appointment> periodAppointments = appointments
                .findByStartTimeGreaterThanEqualAndStartTimeLessThanOrderByStartTime(startAt, endExclusive);
        Map<Long, StaffMetrics> metrics = staffMetrics(paidInvoices, periodAppointments);
        LocalDateTime current = LocalDateTime.now(clock);
        Map<Long, Double> hoursByStaff = new HashMap<>();
        for (TimeEntry entry : timeEntries.findOverlappingPeriod(startAt, endExclusive)) {
            LocalDateTime entryStart = entry.clockIn.isBefore(startAt) ? startAt : entry.clockIn;
            LocalDateTime entryEnd = entry.clockOut == null || entry.clockOut.isAfter(endExclusive)
                    ? (current.isBefore(endExclusive) ? current : endExclusive) : entry.clockOut;
            if (entryEnd.isAfter(entryStart))
                hoursByStaff.merge(entry.staffId, java.time.Duration.between(entryStart, entryEnd).toSeconds() / 3600.0, Double::sum);
        }
        return staff.findAll().stream().map(member -> {
            StaffMetrics metric = metrics.getOrDefault(member.id, StaffMetrics.EMPTY);
            return Map.<String, Object>of("id", member.id, "name", member.name,
                    "turns", metric.turns(), "serviceRevenue", metric.revenue(), "tips", metric.tips(),
                    "commissionRate", member.commissionRate, "commission", metric.commission(),
                    "requestRate", metric.requestRate(), "clockedIn", member.clockedIn,
                    "hoursWorked", Math.round(hoursByStaff.getOrDefault(member.id, 0.0) * 100.0) / 100.0);
        }).toList();
    }

    private Map<Long, StaffMetrics> staffMetrics(List<Invoice> paidInvoices, List<Appointment> periodAppointments) {
        Map<Long, StaffMetricsBuilder> totals = new HashMap<>();
        periodAppointments.stream().filter(a -> "COMPLETED".equals(a.status) && a.staffId != null).forEach(appointment -> {
            StaffMetricsBuilder metric = totals.computeIfAbsent(appointment.staffId, ignored -> new StaffMetricsBuilder());
            metric.completedAppointments++;
            if (appointment.requested) metric.requestedAppointments++;
            metric.turnKeys.add("appointment:" + appointment.id);
        });
        List<Long> invoiceIds = paidInvoices.stream().map(invoice -> invoice.id).toList();
        if (!invoiceIds.isEmpty()) {
            for (InvoiceLine line : invoiceLines.findByInvoiceIdIn(invoiceIds)) {
                if (line.staffId == null) continue;
                StaffMetricsBuilder metric = totals.computeIfAbsent(line.staffId, ignored -> new StaffMetricsBuilder());
                metric.revenue += line.amount;
                metric.tips += line.tipAmount;
                metric.commission += line.commissionAmount;
                metric.turnKeys.add(line.appointmentId == null
                        ? "invoice:" + line.invoiceId : "appointment:" + line.appointmentId);
            }
        }
        Map<Long, StaffMetrics> result = new HashMap<>();
        totals.forEach((staffId, metric) -> result.put(staffId, new StaffMetrics(metric.turnKeys.size(),
                roundMoney(metric.revenue), roundMoney(metric.tips), roundMoney(metric.commission),
                metric.completedAppointments == 0 ? 0 : metric.requestedAppointments * 100.0 / metric.completedAppointments)));
        return result;
    }

    @GetMapping("/gift-cards")
    public List<GiftCard> listGiftCards() { return giftCards.findAll(); }

    @PostMapping("/gift-cards")
    public GiftCard issueGiftCard(@RequestBody GiftCardInput input) {
        if (input.balance() <= 0) throw badRequest("Số dư thẻ phải lớn hơn 0");
        String code = input.code() == null || input.code().isBlank() ? UUID.randomUUID().toString().substring(0, 8).toUpperCase() : input.code().trim().toUpperCase();
        if (giftCards.findByCodeIgnoreCase(code).isPresent()) throw badRequest("Mã thẻ đã tồn tại");
        GiftCard card = new GiftCard(code, input.balance(), input.customerName());
        card.tenantId = branchContext.currentDataTenantId();
        return giftCards.save(card);
    }

    @PostMapping("/gift-cards/redeem")
    @Transactional
    public GiftCard redeemGiftCard(@RequestBody GiftCardRedeem input) {
        GiftCard card = giftCards.findByCodeIgnoreCaseForUpdate(input.code()).orElseThrow(() -> badRequest("Không tìm thấy thẻ quà tặng"));
        if (!card.active || !Double.isFinite(input.amount()) || input.amount() <= 0
                || roundMoney(input.amount()) > card.balance) throw badRequest("Số dư thẻ không đủ hoặc giao dịch không hợp lệ");
        card.balance = roundMoney(card.balance - roundMoney(input.amount()));
        if (card.balance == 0) card.active = false;
        GiftCard redeemed = giftCards.save(card);
        events.publish("gift-cards");
        return redeemed;
    }

    @GetMapping("/campaigns")
    public List<MarketingCampaign> listCampaigns() { return campaigns.findAll(); }

    @PostMapping("/campaigns")
    public MarketingCampaign createCampaign(@RequestBody CampaignInput input) {
        if (input.name() == null || input.name().isBlank() || input.message() == null || input.message().isBlank())
            throw badRequest("Tên chiến dịch và nội dung tin nhắn là bắt buộc");
        MarketingCampaign c = new MarketingCampaign();
        c.tenantId = branchContext.currentDataTenantId();
        c.name = input.name(); c.segment = input.segment() == null ? "ALL" : input.segment();
        c.messageTemplate = input.message(); c.channel = input.channel() == null ? "SMS" : input.channel();
        c.status = "DRAFT"; c.audienceSize = audienceSize(c.segment);
        MarketingCampaign created = campaigns.save(c);
        events.publish("campaigns");
        return created;
    }

    @PostMapping("/campaigns/{id}/schedule")
    public MarketingCampaign scheduleCampaign(@PathVariable Long id, @RequestBody ScheduleInput input) {
        MarketingCampaign c = require(campaigns.findById(id).orElse(null), "Không tìm thấy chiến dịch");
        c.scheduledAt = input.scheduledAt(); c.status = "SCHEDULED";
        MarketingCampaign scheduled = campaigns.save(c);
        events.publish("campaigns");
        return scheduled;
    }

    @PostMapping("/ai/chat")
    @PreAuthorize("permitAll()")
    @Transactional
    public Map<String, Object> aiChat(@RequestBody ChatInput input) {
        if (input.message() == null || input.message().isBlank()) throw badRequest("Vui lòng nhập nội dung");
        Customer customer = input.phone() == null ? null : customers.findByPhone(input.phone()).orElse(null);
        String text = input.message().toLowerCase(Locale.ROOT);
        String intent;
        String answer;
        String action = "FAQ";
        String handoff = "NONE";
        if (text.contains("khiếu nại") || text.contains("complaint") || text.contains("báo giá") || text.contains("phức tạp")) {
            intent = "HUMAN_HANDOFF"; handoff = "PENDING"; action = "ALERT_RECEPTION";
            answer = "Mình đã chuyển yêu cầu cho lễ tân. Nhân viên sẽ hỗ trợ bạn sớm nhất.";
        } else if (input.action() != null && input.action().equalsIgnoreCase("book")) {
            AppointmentInput booking = new AppointmentInput(input.phone(), customer == null ? input.customerName() : customer.fullName,
                    input.serviceId(), input.staffId(), input.startTime(), "AI", input.staffId() != null, input.groupName());
            Map<String, Object> booked = createAppointment(booking);
            intent = "BOOKING"; action = "BOOKED_APPOINTMENT";
            answer = "Đã ghi nhận lịch hẹn #" + booked.get("id") + " lúc " + booked.get("startTime") + ".";
        } else if (text.contains("giá") || text.contains("price") || text.contains("dịch vụ")) {
            intent = "SERVICE_INFO";
            answer = services.findAll().stream().map(s -> s.name + ": " + money(s.price) + " (" + s.durationMins + " phút)")
                    .reduce((a, b) -> a + " • " + b).orElse("Vui lòng liên hệ tiệm để được tư vấn.");
        } else if (text.contains("địa chỉ") || text.contains("giờ mở") || text.contains("opening")) {
            intent = "STORE_INFO"; answer = "Tiệm mở cửa hằng ngày từ 09:00 đến 19:00. Vui lòng liên hệ lễ tân để biết địa chỉ chi nhánh.";
        } else {
            intent = "GENERAL"; answer = "Cảm ơn bạn đã nhắn tin! Bạn cần đặt lịch, hỏi giá dịch vụ hay hỗ trợ từ lễ tân?";
        }
        Conversation conversation = new Conversation();
        conversation.tenantId = branchContext.currentDataTenantId();
        conversation.customerId = customer == null ? null : customer.id; conversation.channel = input.channel() == null ? "WEB_CHAT" : input.channel();
        conversation.createdAt = LocalDateTime.now(clock);
        conversation.transcript = input.message() + "\nAI: " + answer; conversation.intent = intent; conversation.actionTaken = action; conversation.handoffStatus = handoff;
        conversations.save(conversation);
        return Map.of("answer", answer, "intent", intent, "handoff", handoff, "customerName", customer == null ? "" : customer.fullName);
    }

    @GetMapping("/conversations")
    public List<Conversation> listConversations() {
        return conversations.findAll().stream().sorted(Comparator.comparing((Conversation c) -> c.createdAt).reversed()).limit(50).toList();
    }

    private Map<String, Object> appointmentView(Appointment a) {
        Customer c = customers.findById(a.customerId).orElse(null);
        StaffMember s = a.staffId == null ? null : staff.findById(a.staffId).orElse(null);
        SalonService service = a.serviceId == null ? null : services.findById(a.serviceId).orElse(null);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", a.id); view.put("customerId", a.customerId); view.put("customerName", c == null ? "Khách vãng lai" : c.fullName);
        view.put("phone", c == null ? "" : c.phone); view.put("staffId", a.staffId); view.put("staffName", s == null ? "Chưa phân thợ" : s.name);
        view.put("serviceId", a.serviceId); view.put("serviceName", service == null ? "Dịch vụ" : service.name);
        view.put("price", service == null ? 0 : service.price); view.put("startTime", a.startTime); view.put("endTime", a.endTime);
        view.put("status", a.status); view.put("requested", a.requested); view.put("source", a.source); view.put("groupName", a.groupName);
        return view;
    }

    private Map<String, Object> staffView(StaffMember s, StaffMetrics metric) {
        return Map.of("id", s.id, "name", s.name == null ? "" : s.name, "role", s.role, "skills", s.skills == null ? "" : s.skills,
                "commissionRate", s.commissionRate, "active", s.active, "turnsToday", metric.turns(),
                "revenueToday", metric.revenue(), "tipsToday", metric.tips(), "clockedIn", s.clockedIn);
    }

    private void ensureStaffAvailable(Long staffId, LocalDateTime start, LocalDateTime end, Long excludedId) {
        if (!isStaffAvailable(staffId, start, end, excludedId))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Thợ đã có lịch trong khung giờ này");
    }

    private boolean isStaffAvailable(Long staffId, LocalDateTime start, LocalDateTime end, Long excludedId) {
        if (!isWithinShift(staffId, start, end)) return false;
        return appointments.findAll().stream().noneMatch(a -> Objects.equals(a.staffId, staffId)
                && !Objects.equals(a.id, excludedId) && activeAppointment(a.status)
                && start.isBefore(a.endTime) && end.isAfter(a.startTime));
    }

    private StaffMember nextStaff() {
        Map<Long, Long> turnCounts = turnCountsByStaff(LocalDate.now(clock));
        LocalDateTime now = LocalDateTime.now(clock);
        return staff.findAll().stream().filter(s -> s.active)
                .filter(s -> isWithinShift(s.id, now, now.plusMinutes(1)))
                .min(Comparator.comparingLong(s -> turnCounts.getOrDefault(s.id, 0L)))
                .orElseThrow(() -> badRequest("Chưa có thợ đang hoạt động"));
    }
    private boolean isWithinShift(Long staffId, LocalDateTime start, LocalDateTime end) {
        List<StaffShift> dailyShifts = staffShifts.findByShiftDateOrderByStartTime(start.toLocalDate());
        if (dailyShifts.isEmpty()) return true;
        return dailyShifts.stream().filter(shift -> Objects.equals(shift.staffId, staffId))
                .anyMatch(shift -> !start.toLocalTime().isBefore(shift.startTime)
                        && !end.toLocalTime().isAfter(shift.endTime));
    }
    private boolean appointmentsCoveredByShifts(Long staffId, LocalDate date, List<StaffShift> shifts) {
        return appointments.findByStartTimeBetweenOrderByStartTime(date.atStartOfDay(), date.plusDays(1).atStartOfDay()).stream()
                .filter(appointment -> Objects.equals(appointment.staffId, staffId) && activeAppointment(appointment.status))
                .allMatch(appointment -> shifts.stream().anyMatch(shift ->
                        !appointment.startTime.toLocalTime().isBefore(shift.startTime)
                                && !appointment.endTime.toLocalTime().isAfter(shift.endTime)));
    }
    private Map<Long, Long> turnCountsByStaff(LocalDate day) {
        return appointments.findByStartTimeBetweenOrderByStartTime(day.atStartOfDay(), day.plusDays(1).atStartOfDay()).stream()
                .filter(appointment -> appointment.staffId != null && !appointment.requested
                        && appointment.status != null && !Set.of("CANCELLED", "NO_SHOW").contains(appointment.status))
                .collect(java.util.stream.Collectors.groupingBy(appointment -> appointment.staffId, java.util.stream.Collectors.counting()));
    }
    private boolean activeAppointment(String status) {
        return "BOOKED".equals(status) || "WAITING".equals(status) || "IN_SERVICE".equals(status);
    }
    private boolean hasSkill(StaffMember member, String category) {
        return member.skills != null && Arrays.stream(member.skills.split(","))
                .map(String::trim).anyMatch(skill -> skill.equalsIgnoreCase(category));
    }
    private int audienceSize(String segment) {
        LocalDate today = LocalDate.now(clock);
        return (int) customers.findAll().stream().filter(c -> switch (segment.toUpperCase(Locale.ROOT)) {
            case "NEW" -> c.loyaltyPoints == 0;
            case "VIP" -> c.loyaltyPoints >= 100;
            case "BIRTHDAY" -> birthdayThisMonth(c.birthday, today);
            case "WINBACK_30" -> appointments.findAll().stream().noneMatch(a -> Objects.equals(a.customerId, c.id) && a.startTime.isAfter(today.minusDays(30).atStartOfDay()));
            default -> true;
        }).count();
    }
    private List<Double> allocateLineTips(List<ServiceLine> lines, double total, List<TipShareInput> shares) {
        if (total == 0) return new ArrayList<>(Collections.nCopies(lines.size(), 0d));
        if (lines.stream().anyMatch(line -> line.staffId() == null))
            throw badRequest("Hãy phân công kỹ thuật viên trước khi ghi nhận tip");
        if (shares == null || shares.isEmpty())
            return allocateMoney(total, lines.stream().map(ServiceLine::amount).toList());
        if (shares.stream().anyMatch(Objects::isNull)
                || shares.stream().anyMatch(share -> share.staffId() == null || !Double.isFinite(share.amount()) || share.amount() <= 0)
                || shares.stream().map(TipShareInput::staffId).distinct().count() != shares.size())
            throw badRequest("Phân bổ tip không hợp lệ");
        double shareTotal = roundMoney(shares.stream().mapToDouble(TipShareInput::amount).sum());
        if (shareTotal != total) throw badRequest("Tổng tip chia cho thợ phải đúng bằng tip trên hóa đơn");
        List<Double> result = new ArrayList<>(Collections.nCopies(lines.size(), 0d));
        for (TipShareInput share : shares) {
            List<Integer> indexes = new ArrayList<>();
            List<Double> weights = new ArrayList<>();
            for (int i = 0; i < lines.size(); i++) if (Objects.equals(lines.get(i).staffId(), share.staffId())) {
                indexes.add(i); weights.add(lines.get(i).amount());
            }
            if (indexes.isEmpty()) throw badRequest("Thợ nhận tip không thực hiện dịch vụ trên hóa đơn");
            List<Double> amounts = allocateMoney(share.amount(), weights);
            for (int i = 0; i < indexes.size(); i++) result.set(indexes.get(i), amounts.get(i));
        }
        return result;
    }

    private List<Double> allocateMoney(double amount, List<Double> weights) {
        if (weights.isEmpty()) return List.of();
        double safeTotal = roundMoney(amount);
        double weightTotal = weights.stream().mapToDouble(Double::doubleValue).sum();
        List<Double> result = new ArrayList<>(weights.size());
        long centsRemaining = Math.round(safeTotal * 100);
        for (int i = 0; i < weights.size(); i++) {
            long cents = i == weights.size() - 1 || weightTotal == 0
                    ? centsRemaining
                    : Math.min(centsRemaining, Math.round(safeTotal * 100 * weights.get(i) / weightTotal));
            result.add(cents / 100.0);
            centsRemaining -= cents;
        }
        return result;
    }

    private double roundMoney(double amount) {
        return Math.round((amount + Math.copySign(1e-9, amount)) * 100) / 100.0;
    }

    private Map<String, Object> invoiceView(Invoice invoice) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", invoice.id); view.put("appointmentId", invoice.appointmentId); view.put("customerId", invoice.customerId);
        view.put("subtotal", invoice.subtotal); view.put("tax", invoice.tax); view.put("discount", invoice.discount);
        view.put("tipAmount", invoice.tipAmount); view.put("total", invoice.total); view.put("paymentMethod", invoice.paymentMethod);
        view.put("status", invoice.status); view.put("serviceSummary", invoice.serviceSummary); view.put("paidAt", invoice.paidAt);
        view.put("lines", invoiceLines.findByInvoiceIdOrderById(invoice.id));
        view.put("payments", invoicePayments.findByInvoiceIdOrderById(invoice.id));
        view.put("tipAllocations", tipAllocations.findByInvoiceIdOrderById(invoice.id));
        return view;
    }

    private String money(double value) { return String.format(Locale.US, "$%,.2f", value); }
    private boolean contains(String value, String query) { return value != null && value.toLowerCase(Locale.ROOT).contains(query); }
    private String digits(String phone) { return phone == null ? "" : phone.replaceAll("\\D", ""); }
    private boolean birthdayThisMonth(String birthday, LocalDate today) {
        if (birthday == null || birthday.isBlank()) return false;
        try { return LocalDate.parse(birthday).getMonth() == today.getMonth(); }
        catch (java.time.format.DateTimeParseException ignored) { return false; }
    }
    private ResponseStatusException badRequest(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
    private <T> T require(T value, String message) { if (value == null) throw badRequest(message); return value; }

    public record CustomerInput(String name, String phone, String email, String birthday, String notes, String favoriteColor, String nailShape, String preferredStaff) {}
    public record StaffInput(String name, String phone, String email, String password, String role, String skills, String pinCode, double commissionRate) {}
    public record ServiceInput(String category, String name, int durationMins, double price, double commissionRate) {}
    public record AppointmentInput(String phone, String customerName, Long serviceId, Long staffId, LocalDateTime startTime, String source, Boolean requested, String groupName) {}
    public record AppointmentUpdate(String status, LocalDateTime startTime, Long staffId) {}
    public record StaffShiftInput(Long staffId, LocalDate shiftDate, LocalTime startTime, LocalTime endTime) {}
    public record KioskCheckInInput(Long appointmentId, String phone) {}
    public record PaymentInput(Long appointmentId, List<Long> appointmentIds, Long customerId, Long serviceId, Long staffId,
                               double extraCharge, double discount, int redeemPoints, double tip, double taxRate, String paymentMethod,
                               String giftCardCode, List<PaymentPartInput> paymentParts, List<TipShareInput> tipShares) {}
    public record PaymentPartInput(String method, double amount, String giftCardCode) {}
    public record TipShareInput(Long staffId, double amount) {}
    private record ServiceLine(Appointment appointment, SalonService service, Long staffId, Customer customer, double amount) {}
    private record StaffMetrics(long turns, double revenue, double tips, double commission, double requestRate) {
        private static final StaffMetrics EMPTY = new StaffMetrics(0, 0, 0, 0, 0);
    }
    private static class StaffMetricsBuilder {
        private final Set<String> turnKeys = new HashSet<>();
        private long completedAppointments;
        private long requestedAppointments;
        private double revenue;
        private double tips;
        private double commission;
    }
    public record ClockInput(Long staffId, String pin, String method) {}
    public record GiftCardInput(String code, double balance, String customerName) {}
    public record GiftCardRedeem(String code, double amount) {}
    public record CampaignInput(String name, String segment, String message, String channel) {}
    public record ScheduleInput(LocalDateTime scheduledAt) {}
    public record ChatInput(String phone, String customerName, String message, String channel, String action, Long serviceId, Long staffId, LocalDateTime startTime, String groupName) {}
}
