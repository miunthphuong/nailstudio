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

@Configuration
@Profile("!prod")
public class SeedData {
    @Bean
    CommandLineRunner seed(CustomerRepository customers, StaffRepository staff, SalonServiceRepository services,
                           AppointmentRepository appointments, InvoiceRepository invoices, GiftCardRepository cards,
                           PasswordEncoder passwords, Clock clock) {
        return args -> {
            if (services.count() > 0) return;
            SalonService manicure = services.save(new SalonService("Manicure", "Gel Manicure", 60, 35));
            SalonService pedi = services.save(new SalonService("Pedicure", "Spa Pedicure", 75, 42));
            SalonService acrylic = services.save(new SalonService("Acrylic", "Acrylic Full Set", 100, 65));
            services.save(new SalonService("Nail Art", "Nail Art Design", 30, 15));
            StaffMember linh = new StaffMember("Linh Nguyen", "Manicure,Pedicure,Nail Art", .4);
            linh.pinHash = passwords.encode("1234"); linh.turnsToday = 3; linh.revenueToday = 145; linh.tipsToday = 18;
            staff.save(linh);
            StaffMember mai = new StaffMember("Mai Tran", "Manicure,Pedicure,Acrylic", .4);
            mai.pinHash = passwords.encode("2345"); mai.turnsToday = 2; mai.revenueToday = 98; mai.tipsToday = 12;
            staff.save(mai);
            StaffMember an = new StaffMember("An Pham", "Manicure,Acrylic,Nail Art", .45);
            an.pinHash = passwords.encode("3456"); an.turnsToday = 2; an.revenueToday = 85; an.tipsToday = 9.5;
            staff.save(an);
            Customer emily = new Customer("Emily Carter", "+1 415 555 0123", 245, "Thích màu nude; dị ứng latex");
            emily.email = "emily@example.com"; emily.birthday = LocalDate.now(clock).plusDays(12).toString();
            emily.favoriteColor = "Nude"; emily.nailShape = "Almond"; emily.preferredStaff = linh.name;
            customers.save(emily);
            Customer sophia = new Customer("Sophia Nguyen", "+1 415 555 0188", 120, "Khách VIP, thích gel");
            sophia.favoriteColor = "Rose pink"; sophia.nailShape = "Oval";
            customers.save(sophia);
            Customer mia = new Customer("Mia Johnson", "+1 415 555 0164", 45, "");
            customers.save(mia);
            LocalDateTime base = LocalDate.now(clock).atTime(17, 15);
            Appointment a = new Appointment();
            a.customerId = emily.id; a.staffId = linh.id; a.serviceId = manicure.id; a.startTime = base;
            a.endTime = base.plusMinutes(manicure.durationMins); a.status = "BOOKED"; a.requested = true; a.source = "ONLINE";
            appointments.save(a);
            Appointment b = new Appointment();
            b.customerId = sophia.id; b.staffId = mai.id; b.serviceId = pedi.id; b.startTime = base.plusMinutes(30);
            b.endTime = b.startTime.plusMinutes(pedi.durationMins); b.status = "WAITING"; b.source = "WALK_IN";
            appointments.save(b);
            Invoice demoInvoice = new Invoice();
            demoInvoice.customerId = mia.id; demoInvoice.subtotal = 65; demoInvoice.tipAmount = 10;
            demoInvoice.total = 75; demoInvoice.paymentMethod = "CASH"; demoInvoice.serviceSummary = acrylic.name;
            demoInvoice.paidAt = LocalDateTime.now(clock).minusMinutes(25); invoices.save(demoInvoice);
            cards.save(new GiftCard("NAIL-2026", 50, "Mia Johnson"));
        };
    }
}
