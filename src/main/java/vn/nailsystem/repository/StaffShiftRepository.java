package vn.nailsystem.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.StaffShift;

import java.time.LocalDate;
import java.util.List;

public interface StaffShiftRepository extends JpaRepository<StaffShift, Long> {
    List<StaffShift> findByShiftDateOrderByStartTime(LocalDate shiftDate);
    List<StaffShift> findByStaffIdAndShiftDateOrderByStartTime(Long staffId, LocalDate shiftDate);
}
