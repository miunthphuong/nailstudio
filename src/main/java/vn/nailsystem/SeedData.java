package vn.nailsystem;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import vn.nailsystem.model.*;
import vn.nailsystem.repository.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;

@Configuration
@Profile("!prod")
public class SeedData {
    @Bean
    CommandLineRunner seed(CustomerRepository customers, StaffRepository staff, SalonServiceRepository services,
                           AppointmentRepository appointments, InvoiceRepository invoices, GiftCardRepository cards,
                           PasswordEncoder passwords, Clock clock, BranchRepository branches,
                           @Value("${app.bootstrap.tenant-id:nail-studio}") String tenantId) {
        return args -> {
            if (services.countByTenantId(tenantId) == 0) {
                SalonService manicure = saveService(services, tenantId, "Manicure", "Gel Manicure", 60, 35);
                SalonService pedi = saveService(services, tenantId, "Pedicure", "Spa Pedicure", 75, 42);
                SalonService acrylic = saveService(services, tenantId, "Acrylic", "Acrylic Full Set", 100, 65);
                saveService(services, tenantId, "Nail Art", "Nail Art Design", 30, 15);
                StaffMember linh = saveStaff(staff, tenantId, passwords, "Linh Nguyen", "Manicure,Pedicure,Nail Art", "1234", .4);
                linh.turnsToday = 3; linh.revenueToday = 145; linh.tipsToday = 18; staff.save(linh);
                StaffMember mai = saveStaff(staff, tenantId, passwords, "Mai Tran", "Manicure,Pedicure,Acrylic", "2345", .4);
                mai.turnsToday = 2; mai.revenueToday = 98; mai.tipsToday = 12; staff.save(mai);
                StaffMember an = saveStaff(staff, tenantId, passwords, "An Pham", "Manicure,Acrylic,Nail Art", "3456", .45);
                an.turnsToday = 2; an.revenueToday = 85; an.tipsToday = 9.5; staff.save(an);
                Customer emily = saveCustomer(customers, tenantId, "Emily Carter", "+1 415 555 0123", 245, "Thích màu nude; dị ứng latex");
                emily.email = "emily@example.com"; emily.birthday = LocalDate.now(clock).plusDays(12).toString();
                emily.favoriteColor = "Nude"; emily.nailShape = "Almond"; emily.preferredStaff = linh.name;
                customers.save(emily);
                Customer sophia = saveCustomer(customers, tenantId, "Sophia Nguyen", "+1 415 555 0188", 120, "Khách VIP, thích gel");
                sophia.favoriteColor = "Rose pink"; sophia.nailShape = "Oval"; customers.save(sophia);
                Customer mia = saveCustomer(customers, tenantId, "Mia Johnson", "+1 415 555 0164", 45, "");
                customers.save(mia);
                LocalDateTime base = LocalDate.now(clock).atTime(17, 15);
                Appointment a = new Appointment();
                a.tenantId = tenantId; a.customerId = emily.id; a.staffId = linh.id; a.serviceId = manicure.id; a.startTime = base;
                a.endTime = base.plusMinutes(manicure.durationMins); a.status = "BOOKED"; a.requested = true; a.source = "ONLINE";
                appointments.save(a);
                Appointment b = new Appointment();
                b.tenantId = tenantId; b.customerId = sophia.id; b.staffId = mai.id; b.serviceId = pedi.id; b.startTime = base.plusMinutes(30);
                b.endTime = b.startTime.plusMinutes(pedi.durationMins); b.status = "WAITING"; b.source = "WALK_IN";
                appointments.save(b);
                Invoice demoInvoice = new Invoice();
                demoInvoice.tenantId = tenantId; demoInvoice.customerId = mia.id; demoInvoice.subtotal = 65; demoInvoice.tipAmount = 10;
                demoInvoice.total = 75; demoInvoice.paymentMethod = "CASH"; demoInvoice.serviceSummary = acrylic.name;
                demoInvoice.paidAt = LocalDateTime.now(clock).minusMinutes(25); invoices.save(demoInvoice);
                GiftCard demoCard = new GiftCard("NAIL-2026", 50, "Mia Johnson");
                demoCard.tenantId = tenantId; cards.save(demoCard);
            }

            List<SalonService> mainServices = services.findAllByTenantIdOrderById(tenantId);
            for (Branch branch : branches.findAllByTenantIdAndActiveTrueOrderByPrimaryBranchDescNameAsc(tenantId)) {
                if (branch.primaryBranch) continue;
                if (services.countByTenantId(branch.dataTenantId) == 0) {
                    for (SalonService source : mainServices) {
                        SalonService copy = new SalonService(source.category, source.name, source.durationMins, source.price);
                        copy.tenantId = branch.dataTenantId;
                        copy.commissionRate = source.commissionRate;
                        copy.active = source.active;
                        services.save(copy);
                    }
                }
                if (staff.findAllByTenantIdOrderById(branch.dataTenantId).isEmpty()
                        && customers.countByTenantId(branch.dataTenantId) == 0) {
                    seedDemoBranch(branch, staff, customers, services, appointments, cards, passwords, clock);
                }
            }
        };
    }

    private static SalonService saveService(SalonServiceRepository services, String tenantId,
                                           String category, String name, int duration, double price) {
        SalonService service = new SalonService(category, name, duration, price);
        service.tenantId = tenantId;
        return services.save(service);
    }

    private static StaffMember saveStaff(StaffRepository staff, String tenantId, PasswordEncoder passwords,
                                         String name, String skills, String pin, double commission) {
        StaffMember member = new StaffMember(name, skills, commission);
        member.tenantId = tenantId;
        member.pinHash = passwords.encode(pin);
        return staff.save(member);
    }

    private static Customer saveCustomer(CustomerRepository customers, String tenantId,
                                         String name, String phone, int points, String notes) {
        Customer customer = new Customer(name, phone, points, notes);
        customer.tenantId = tenantId;
        return customers.save(customer);
    }

    private static void seedDemoBranch(Branch branch, StaffRepository staff, CustomerRepository customers,
                                       SalonServiceRepository services, AppointmentRepository appointments,
                                       GiftCardRepository cards, PasswordEncoder passwords, Clock clock) {
        String suffix = branch.code.substring(branch.code.length() - 1);
        StaffMember first = saveStaff(staff, branch.dataTenantId, passwords, "Linh Nguyen · " + branch.name,
                "Manicure,Pedicure,Nail Art", "4567", .4);
        saveStaff(staff, branch.dataTenantId, passwords, "Mai Tran · " + branch.name,
                "Manicure,Pedicure,Acrylic", "5678", .4);
        saveStaff(staff, branch.dataTenantId, passwords, "An Pham · " + branch.name,
                "Manicure,Acrylic,Nail Art", "6789", .45);
        Customer customer = saveCustomer(customers, branch.dataTenantId,
                "Sample Customer · " + branch.name, "+1 415 555 02" + suffix + "1", 25, "Demo record");
        saveCustomer(customers, branch.dataTenantId,
                "Loyalty Customer · " + branch.name, "+1 415 555 02" + suffix + "2", 120, "Demo record");
        SalonService service = services.findAllByTenantIdOrderById(branch.dataTenantId).stream()
                .filter(item -> item.active).findFirst().orElse(null);
        if (service != null) {
            LocalDateTime start = LocalDate.now(clock).plusDays(1).atTime(10, 30);
            Appointment appointment = new Appointment();
            appointment.tenantId = branch.dataTenantId; appointment.customerId = customer.id;
            appointment.staffId = first.id; appointment.serviceId = service.id;
            appointment.startTime = start; appointment.endTime = start.plusMinutes(service.durationMins);
            appointment.source = "ONLINE"; appointment.status = "BOOKED";
            appointments.save(appointment);
        }
        GiftCard card = new GiftCard("BRANCH" + suffix + "-DEMO", 50, customer.fullName);
        card.tenantId = branch.dataTenantId;
        cards.save(card);
    }
}
