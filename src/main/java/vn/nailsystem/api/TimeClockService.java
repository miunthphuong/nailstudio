package vn.nailsystem.api;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import vn.nailsystem.model.StaffMember;
import vn.nailsystem.model.TimeEntry;
import vn.nailsystem.repository.StaffRepository;
import vn.nailsystem.repository.TimeEntryRepository;
import vn.nailsystem.api.SalonController.ClockInput;

import java.time.LocalDateTime;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;

@Service
public class TimeClockService {
    private final StaffRepository staff;
    private final TimeEntryRepository timeEntries;
    private final PasswordEncoder passwords;
    private final SalonEvents events;
    private final Clock clock;
    private final BranchContext branchContext;

    public TimeClockService(StaffRepository staff, TimeEntryRepository timeEntries, PasswordEncoder passwords,
                            SalonEvents events, Clock clock, BranchContext branchContext) {
        this.staff = staff; this.timeEntries = timeEntries; this.passwords = passwords;
        this.events = events; this.clock = clock; this.branchContext = branchContext;
    }

    @Transactional
    public Map<String, Object> clock(ClockInput input) {
        StaffMember member = staff.findById(input.staffId()).orElseThrow(() -> badRequest("Không tìm thấy nhân viên"));
        if (!member.active) throw badRequest("Nhân viên không hoạt động");
        if (member.pinHash == null || !passwords.matches(input.pin(), member.pinHash))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Mã PIN không đúng");
        return toggle(member, input.method() == null ? "PIN" : input.method());
    }

    @Transactional
    public Map<String, Object> clockWithVerifiedQr(Long staffId) {
        StaffMember member = staff.findById(staffId).orElseThrow(() -> badRequest("Không tìm thấy nhân viên"));
        if (!member.active) throw badRequest("Nhân viên không hoạt động");
        return toggle(member, "QR");
    }

    private Map<String, Object> toggle(StaffMember member, String method) {
        Optional<TimeEntry> open = timeEntries.findFirstByStaffIdAndClockOutIsNullOrderByClockInDesc(member.id);
        TimeEntry entry;
        if (open.isPresent()) {
            entry = open.get(); entry.clockOut = LocalDateTime.now(clock); member.clockedIn = false;
        } else {
            entry = new TimeEntry(); entry.staffId = member.id; entry.clockIn = LocalDateTime.now(clock);
            entry.tenantId = branchContext.currentDataTenantId();
            entry.method = method; member.clockedIn = true;
        }
        staff.save(member); timeEntries.save(entry); events.publish("staff");
        return Map.of("staff", member.name, "clockedIn", member.clockedIn, "time", LocalDateTime.now(clock).toString());
    }

    private ResponseStatusException badRequest(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
