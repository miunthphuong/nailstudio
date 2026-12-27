package vn.nailsystem.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.InvoiceLine;
import java.util.List;
import java.util.Collection;
public interface InvoiceLineRepository extends JpaRepository<InvoiceLine, Long> {
    List<InvoiceLine> findByInvoiceIdOrderById(Long invoiceId);
    List<InvoiceLine> findByInvoiceIdIn(Collection<Long> invoiceIds);
    List<InvoiceLine> findByAppointmentIdIn(Collection<Long> appointmentIds);
    List<InvoiceLine> findByCustomerId(Long customerId);
}
