package vn.nailsystem.api;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import vn.nailsystem.model.*;
import vn.nailsystem.repository.*;

import java.time.LocalDate;
import java.time.Clock;
import java.util.*;

@RestController
@RequestMapping("/api/me")
public class MeController {
    private final UserAccountRepository accounts;
    private final StaffRepository staff;
    private final AppointmentRepository appointments;
    private final InvoiceRepository invoices;
    private final CustomerRepository customers;
    private final SalonServiceRepository services;
    private final InvoiceLineRepository invoiceLines;
    private final TipAllocationRepository tipAllocations;
    private final StaffShiftRepository staffShifts;
    private final TimeClockService timeClock;
    private final Clock clock;

    public MeController(UserAccountRepository accounts, StaffRepository staff, AppointmentRepository appointments,
                        InvoiceRepository invoices, CustomerRepository customers, SalonServiceRepository services,
                        InvoiceLineRepository invoiceLines, TipAllocationRepository tipAllocations,
                        StaffShiftRepository staffShifts, TimeClockService timeClock, Clock clock) {
        this.accounts = accounts; this.staff = staff; this.appointments = appointments;
        this.invoices = invoices; this.customers = customers; this.services = services;
        this.invoiceLines = invoiceLines; this.tipAllocations = tipAllocations;
        this.staffShifts = staffShifts;
        this.timeClock = timeClock; this.clock = clock;
    }

    @GetMapping("/technician")
    @PreAuthorize("hasRole('TECHNICIAN')")
    public Map<String, Object> technician(Authentication authentication,
                                          @RequestParam(required = false) String date) {
        UserAccount account = accounts.findByEmailIgnoreCase(authentication.getName()).orElseThrow();
        StaffMember member = staff.findById(account.staffId).orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        LocalDate day = date == null ? LocalDate.now(clock) : LocalDate.parse(date);
        List<Map<String, Object>> myAppointments = appointments.findByStartTimeBetweenOrderByStartTime(day.atStartOfDay(), day.plusDays(1).atStartOfDay())
                .stream().filter(a -> Objects.equals(a.staffId, member.id)).map(a -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", a.id); item.put("customerId", a.customerId); item.put("serviceId", a.serviceId);
                    item.put("customerName", customers.findById(a.customerId).map(c -> c.fullName).orElse("Khách hàng"));
                    item.put("serviceName", services.findById(a.serviceId).map(s -> s.name).orElse("Dịch vụ"));
                    item.put("startTime", a.startTime); item.put("endTime", a.endTime);
                    item.put("status", a.status); item.put("requested", a.requested); item.put("source", a.source);
                    return item;
                }).toList();
        List<Invoice> paidToday = invoices.findByPaidAtBetween(day.atStartOfDay(), day.plusDays(1).atStartOfDay());
        List<Long> invoiceIds = paidToday.stream().map(invoice -> invoice.id).toList();
        List<InvoiceLine> lines = invoiceIds.isEmpty() ? List.of() : invoiceLines.findByInvoiceIdIn(invoiceIds).stream()
                .filter(line -> Objects.equals(line.staffId, member.id)).toList();
        List<TipAllocation> allocations = invoiceIds.isEmpty() ? List.of() : tipAllocations.findByInvoiceIdIn(invoiceIds).stream()
                .filter(allocation -> Objects.equals(allocation.staffId, member.id)).toList();
        Set<Long> invoicesWithAllocations = allocations.stream().map(allocation -> allocation.invoiceId).collect(java.util.stream.Collectors.toSet());
        double todayTips = allocations.stream().mapToDouble(allocation -> allocation.amount).sum()
                + lines.stream().filter(line -> !invoicesWithAllocations.contains(line.invoiceId)).mapToDouble(line -> line.tipAmount).sum();
        long completedTurns = myAppointments.stream().filter(a -> "COMPLETED".equals(a.get("status"))).count();
        List<Map<String, Object>> myShifts = staffShifts.findByStaffIdAndShiftDateOrderByStartTime(member.id, day).stream()
                .map(shift -> Map.<String, Object>of("startTime", shift.startTime, "endTime", shift.endTime)).toList();
        return Map.of("staffId", member.id, "name", member.name, "turns", completedTurns,
                "revenue", lines.stream().mapToDouble(line -> line.amount).sum(), "tips", todayTips,
                "commission", lines.stream().mapToDouble(line -> line.commissionAmount).sum(), "clockedIn", member.clockedIn,
                "commissionRate", member.commissionRate,
                "appointments", myAppointments, "shifts", myShifts);
    }

    @PostMapping("/time-clock")
    @PreAuthorize("hasRole('TECHNICIAN')")
    public Map<String, Object> clock(Authentication authentication, @RequestBody SalonController.ClockInput input) {
        UserAccount account = accounts.findByEmailIgnoreCase(authentication.getName()).orElseThrow();
        if (!Objects.equals(account.staffId, input.staffId()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn chỉ được chấm công cho tài khoản của mình");
        return timeClock.clock(input);
    }
}
