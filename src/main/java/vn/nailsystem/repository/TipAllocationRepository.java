package vn.nailsystem.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.TipAllocation;
import java.util.List;
import java.util.Collection;
public interface TipAllocationRepository extends JpaRepository<TipAllocation, Long> {
    List<TipAllocation> findByInvoiceIdOrderById(Long invoiceId);
    List<TipAllocation> findByInvoiceIdIn(Collection<Long> invoiceIds);
}
