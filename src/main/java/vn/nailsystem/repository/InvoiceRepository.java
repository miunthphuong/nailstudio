package vn.nailsystem.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.Invoice;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Collection;
public interface InvoiceRepository extends JpaRepository<Invoice, Long> {
    List<Invoice> findByPaidAtBetween(LocalDateTime from, LocalDateTime to);
    List<Invoice> findByPaidAtGreaterThanEqualAndPaidAtLessThan(LocalDateTime from, LocalDateTime to);
    List<Invoice> findByAppointmentIdIn(Collection<Long> appointmentIds);
}
