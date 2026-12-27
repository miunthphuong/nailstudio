package vn.nailsystem.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.ServicePhoto;
import java.util.List;

public interface ServicePhotoRepository extends JpaRepository<ServicePhoto, Long> {
    List<ServicePhoto> findByCustomerIdOrderByUploadedAtDesc(Long customerId);
}
