package vn.nailsystem.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.InvoicePayment;
import java.util.List;
public interface InvoicePaymentRepository extends JpaRepository<InvoicePayment, Long> {
    List<InvoicePayment> findByInvoiceIdOrderById(Long invoiceId);
}
