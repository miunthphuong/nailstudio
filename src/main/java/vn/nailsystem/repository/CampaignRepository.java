package vn.nailsystem.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.MarketingCampaign;
public interface CampaignRepository extends JpaRepository<MarketingCampaign, Long> {}
