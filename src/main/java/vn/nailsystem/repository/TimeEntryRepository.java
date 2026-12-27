package vn.nailsystem.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.nailsystem.model.TimeEntry;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
public interface TimeEntryRepository extends JpaRepository<TimeEntry, Long> {
    Optional<TimeEntry> findFirstByStaffIdAndClockOutIsNullOrderByClockInDesc(Long staffId);
    @Query("select entry from TimeEntry entry where entry.clockIn < :to and (entry.clockOut is null or entry.clockOut > :from)")
    List<TimeEntry> findOverlappingPeriod(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
