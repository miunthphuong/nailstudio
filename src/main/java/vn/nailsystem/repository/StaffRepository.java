package vn.nailsystem.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.StaffMember;
public interface StaffRepository extends JpaRepository<StaffMember, Long> {}
