# Nail Studio · AI 360 CX

Ứng dụng web quản lý tiệm nail viết bằng Java 17 / Spring Boot, giao diện responsive song ngữ Tiếng Việt/English. Chọn ngôn ngữ tại góc trên bên phải; lựa chọn được lưu trong trình duyệt. Khu vực kinh doanh mặc định là Hoa Kỳ (USD, America/Los_Angeles); local dùng H2 và môi trường production dùng PostgreSQL/Flyway.

## Chạy ứng dụng local

```bash
export APP_BOOTSTRAP_ADMIN_EMAIL="your-owner@email.example"
export APP_BOOTSTRAP_ADMIN_PASSWORD="use-a-unique-password-of-12+-chars"
mvn spring-boot:run
```

Mở [http://localhost:8080](http://localhost:8080). Lần chạy đầu, hệ thống tạo dữ liệu minh họa; CSDL nằm trong `data/`. Có thể chạy kiểm tra biên dịch/test bằng:

```bash
mvn test
```

## Các luồng đã có

- Dashboard và phân tích doanh thu; lịch đặt, đổi trạng thái, phân thợ theo lượt, check-in, bảng chờ SSE.
- POS: hóa đơn gồm nhiều lịch, phụ phí, giảm giá, đổi điểm loyalty, thuế, chia thanh toán tiền mặt/Gift Card, phân bổ tip theo thợ và chặn thanh toán trùng lịch.
- CRM: tạo/tìm hồ sơ, lịch sử dịch vụ/hóa đơn và ảnh PNG/JPEG đã kiểm tra nội dung/kích thước, lưu sở thích, dị ứng và điểm; thẻ quà tặng phát hành/trừ số dư.
- Dịch vụ/giá, kỹ năng nhân viên, lịch ca theo ngày có kiểm tra giờ trống và ngăn xóa ca đang bao phủ lịch hẹn, PIN chấm công vào/ra ca, QR chấm công một lần hết hạn sau 2 phút, báo cáo kỳ lương theo giờ đã chấm công/doanh thu/tip/hoa hồng, xuất CSV và in biên lai.
- AI Receptionist demo: FAQ cơ bản, đặt lịch theo thông tin có cấu trúc, lưu hội thoại và chuyển tiếp lễ tân.
- Marketing: phân khúc khách hàng, tạo/lên lịch chiến dịch nháp và mô tả các flow vận hành.

Đơn vị giá trong demo là USD; mỗi $10 thanh toán tích 1 điểm, 100 điểm đổi $10. Thuế phải được cấu hình theo địa chỉ và loại dịch vụ thực tế của tiệm; không dùng mặc định 0% để tính hóa đơn production.

## Ghi chú triển khai

Ứng dụng hỗ trợ ba chi nhánh với vùng dữ liệu tách biệt cho lịch hẹn, khách hàng, nhân sự, dịch vụ, hóa đơn, gift card, ca làm, chấm công, marketing và CRM. Chi nhánh chính giữ nguyên dữ liệu cũ; tài khoản Admin có thể chuyển chi nhánh ở thanh bên. Tài khoản nhân viên chỉ truy cập chi nhánh được gán. Tên chi nhánh luôn hiển thị bằng tiếng Anh; Admin có thể chọn màu riêng cho từng chi nhánh bằng ô màu cạnh bộ chọn, màu được lưu dùng chung và không thể trùng trong cùng tenant. Tên mặc định là Main Branch, Branch 2 và Branch 3 để có thể thay bằng tên thực tế sau này. Đăng nhập và RBAC cho nhân viên đã có; khu vực khách hàng chưa có tài khoản/OTP để xem lịch sử và tự dời/hủy lịch. Lịch ca hiện là lịch theo ngày, chưa hỗ trợ ca lặp hoặc kéo-thả. Báo cáo lương chỉ tổng hợp giờ chấm công, doanh thu đã thanh toán, tip và hoa hồng, không thay thế hệ thống tính lương tuân thủ pháp luật. Ảnh được lưu tại `SERVICE_PHOTOS_DIRECTORY` (mặc định `./data/service-photos`); production cần backup/persistent storage.

Stripe/Square, SMS/email/thoại (Twilio/SendGrid/Zalo/WhatsApp) và LLM chưa được kết nối do cần nhà cung cấp, tài khoản và khóa API của chủ tiệm. Thẻ tín dụng/Apple Pay/Google Pay hiện bị từ chối rõ ràng; chỉ tiền mặt và Gift Card được ghi nhận/thực hiện. Biên lai có thể in tại máy; gửi biên lai, chiến dịch và AI chưa gửi tin hoặc gọi ra ngoài. Thuế suất phải được cấu hình theo địa chỉ và dịch vụ thực tế; không dùng mặc định 0% để tính hóa đơn production.

Trước khi vận hành production, cần cấu hình PostgreSQL, thông tin thuế/địa chỉ, tài khoản nhà cung cấp thanh toán và nhắn tin, chính sách đồng ý nhận tiếp thị, sao lưu/khôi phục và xác minh các yêu cầu tuân thủ tại địa phương. Đặt `APP_PUBLIC_BASE_URL` thành URL HTTPS công khai của ứng dụng để QR chấm công đưa nhân viên về đúng máy chủ (mặc định local: `http://localhost:8080`).

API chính bắt đầu bằng `/api`: `/dashboard`, `/analytics`, `/appointments`, `/availability`, `/turn-board`, `/invoices`, `/customers`, `/services`, `/staff`, `/payroll`, `/gift-cards`, `/campaigns`, `/ai/chat`, `/conversations`, `/events` (SSE).
