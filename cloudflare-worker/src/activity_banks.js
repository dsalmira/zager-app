// Zager v13.0 — Offline Vietnamese content banks & validators (zero external API quota)

export const TRIVIA_CATEGORIES = [
  "Tất cả",
  "Khoa học",
  "Địa lý",
  "Lịch sử VN",
  "Văn hóa & Đời sống",
  "Công nghệ",
  "Thể thao & Giải trí",
  "Đố mẹo"
];

export const TRIVIA_BANK = [
  // Khoa học (30)
  { cat: "Khoa học", q: "Hành tinh nào lớn nhất trong Hệ Mặt Trời?", options: ["Sao Thổ", "Sao Mộc", "Sao Hải Vương", "Sao Hỏa"], answer: 1 },
  { cat: "Khoa học", q: "Ký hiệu hóa học của Vàng là gì?", options: ["Ag", "Gd", "Au", "Fe"], answer: 2 },
  { cat: "Khoa học", q: "Nước sôi ở nhiệt độ bao nhiêu độ C ở áp suất khí quyển chuẩn?", options: ["90°C", "95°C", "100°C", "110°C"], answer: 2 },
  { cat: "Khoa học", q: "Cơ quan nào trong cơ thể người bơm máu đi khắp cơ thể?", options: ["Phổi", "Gan", "Tim", "Thận"], answer: 2 },
  { cat: "Khoa học", q: "Khí nào chiếm tỷ lệ lớn nhất trong khí quyển Trái Đất?", options: ["Oxy", "Nitơ", "CO₂", "Argon"], answer: 1 },
  { cat: "Khoa học", q: "Tốc độ ánh sáng trong chân không xấp xỉ bao nhiêu?", options: ["30.000 km/s", "150.000 km/s", "300.000 km/s", "3.000.000 km/s"], answer: 2 },
  { cat: "Khoa học", q: "Cây xanh quang hợp cần hấp thụ khí nào?", options: ["Oxy", "Nitơ", "CO₂", "Hydro"], answer: 2 },
  { cat: "Khoa học", q: "Hành tinh nào được gọi là Hành tinh Đỏ?", options: ["Sao Kim", "Sao Hỏa", "Sao Thủy", "Sao Mộc"], answer: 1 },
  { cat: "Khoa học", q: "Đơn vị đo cường độ dòng điện là gì?", options: ["Volt", "Watt", "Ampe", "Ohm"], answer: 2 },
  { cat: "Khoa học", q: "Máu có màu đỏ chủ yếu nhờ nguyên tố nào trong hemoglobin?", options: ["Canxi", "Sắt", "Kẽm", "Magie"], answer: 1 },
  { cat: "Khoa học", q: "Loài động vật nào là động vật có vú lớn nhất trên Trái Đất?", options: ["Voi châu Phi", "Cá mập voi", "Cá voi xanh", "Hươu cao cổ"], answer: 2 },
  { cat: "Khoa học", q: "Kim loại nào ở thể lỏng ở nhiệt độ phòng?", options: ["Chì", "Thủy ngân", "Nhôm", "Natri"], answer: 1 },
  { cat: "Khoa học", q: "Người lớn bình thường có bao nhiêu chiếc răng (tính cả răng khôn)?", options: ["28", "30", "32", "36"], answer: 2 },
  { cat: "Khoa học", q: "Đơn vị đo công suất điện là gì?", options: ["Joule", "Watt", "Newton", "Hertz"], answer: 1 },
  { cat: "Khoa học", q: "Vitamin nào cơ thể tự tổng hợp khi tiếp xúc ánh nắng mặt trời?", options: ["Vitamin A", "Vitamin B12", "Vitamin C", "Vitamin D"], answer: 3 },
  { cat: "Khoa học", q: "Nguyên tố hóa học nhẹ nhất trong bảng tuần hoàn là gì?", options: ["Heli", "Hydro", "Liti", "Carbon"], answer: 1 },
  { cat: "Khoa học", q: "Hành tinh nào gần Mặt Trời nhất?", options: ["Sao Thủy", "Sao Kim", "Trái Đất", "Sao Hỏa"], answer: 0 },
  { cat: "Khoa học", q: "Âm thanh truyền nhanh nhất trong môi trường nào?", options: ["Chân không", "Không khí", "Nước", "Chất rắn"], answer: 3 },
  { cat: "Khoa học", q: "Cầu vồng thường có bao nhiêu màu cơ bản?", options: ["5", "6", "7", "8"], answer: 2 },
  { cat: "Khoa học", q: "Chất nào cứng nhất trong tự nhiên?", options: ["Thạch anh", "Sắt", "Kim cương", "Corundum"], answer: 2 },
  { cat: "Khoa học", q: "Số xương trong cơ thể người trưởng thành xấp xỉ bao nhiêu?", options: ["156", "186", "206", "246"], answer: 2 },
  { cat: "Khoa học", q: "Ký hiệu hóa học của Bạc là gì?", options: ["Si", "Ag", "Ar", "Be"], answer: 1 },
  { cat: "Khoa học", q: "Nhiệt độ đóng băng của nước tinh khiết là bao nhiêu độ F?", options: ["0°F", "16°F", "32°F", "40°F"], answer: 2 },
  { cat: "Khoa học", q: "Mặt Trăng quay hết một vòng quanh Trái Đất mất khoảng bao lâu?", options: ["7 ngày", "14 ngày", "27,3 ngày", "365 ngày"], answer: 2 },
  { cat: "Khoa học", q: "Đơn vị đo lực trong hệ SI là gì?", options: ["Pascal", "Newton", "Tesla", "Coulomb"], answer: 1 },
  { cat: "Khoa học", q: "Cấu trúc mang thông tin di truyền trong tế bào là gì?", options: ["ADN", "Protein", "Lipid", "Enzyme"], answer: 0 },
  { cat: "Khoa học", q: "Tầng nào của khí quyển bảo vệ Trái Đất khỏi tia cực tím?", options: ["Tầng đối lưu", "Tầng ozon", "Tầng điện ly", "Tầng ngoại"], answer: 1 },
  { cat: "Khoa học", q: "Loài chim nào có thể bay lùi?", options: ["Chim ưng", "Chim ruồi", "Chim én", "Chim cánh cụt"], answer: 1 },
  { cat: "Khoa học", q: "Hành tinh nào nổi bật với hệ thống vành đai lớn và rõ nhất?", options: ["Sao Mộc", "Sao Thổ", "Sao Thiên Vương", "Sao Kim"], answer: 1 },
  { cat: "Khoa học", q: "Thủy triều trên Trái Đất chủ yếu do lực hấp dẫn của thiên thể nào?", options: ["Sao Hỏa", "Mặt Trăng", "Sao Mộc", "Sao Thủy"], answer: 1 },

  // Địa lý (30)
  { cat: "Địa lý", q: "Thủ đô của Nhật Bản là thành phố nào?", options: ["Osaka", "Kyoto", "Tokyo", "Sapporo"], answer: 2 },
  { cat: "Địa lý", q: "Đỉnh núi cao nhất Việt Nam là gì?", options: ["Bà Đen", "Langbiang", "Fansipan", "Bạch Mã"], answer: 2 },
  { cat: "Địa lý", q: "Đại dương nào lớn nhất thế giới?", options: ["Đại Tây Dương", "Ấn Độ Dương", "Bắc Băng Dương", "Thái Bình Dương"], answer: 3 },
  { cat: "Địa lý", q: "Sa mạc nóng lớn nhất thế giới là sa mạc nào?", options: ["Gobi", "Sahara", "Kalahari", "Atacama"], answer: 1 },
  { cat: "Địa lý", q: "Sông nào dài nhất đi qua nhiều quốc gia ở châu Phi?", options: ["Congo", "Nile", "Zambezi", "Niger"], answer: 1 },
  { cat: "Địa lý", q: "Quốc gia nào có diện tích lớn nhất thế giới?", options: ["Canada", "Trung Quốc", "Hoa Kỳ", "Nga"], answer: 3 },
  { cat: "Địa lý", q: "Vịnh Hạ Long thuộc tỉnh nào của Việt Nam?", options: ["Hải Phòng", "Quảng Ninh", "Thanh Hóa", "Ninh Bình"], answer: 1 },
  { cat: "Địa lý", q: "Thủ đô của nước Pháp là gì?", options: ["Lyon", "Marseille", "Paris", "Nice"], answer: 2 },
  { cat: "Địa lý", q: "Thành phố nào được mệnh danh là thành phố ngàn hoa?", options: ["Nha Trang", "Đà Lạt", "Sa Pa", "Huế"], answer: 1 },
  { cat: "Địa lý", q: "Đỉnh núi cao nhất thế giới là gì?", options: ["K2", "Everest", "Kangchenjunga", "Kilimanjaro"], answer: 1 },
  { cat: "Địa lý", q: "Kênh đào Suez nối hai vùng biển nào?", options: ["Địa Trung Hải & Biển Đỏ", "Thái Bình Dương & Đại Tây Dương", "Biển Đen & Biển Caspi", "Biển Đông & Ấn Độ Dương"], answer: 0 },
  { cat: "Địa lý", q: "Quốc gia nào nằm ở cả hai châu lục Âu và Á?", options: ["Đức", "Ai Cập", "Thổ Nhĩ Kỳ", "Hy Lạp"], answer: 2 },
  { cat: "Địa lý", q: "Đảo lớn nhất Việt Nam là đảo nào?", options: ["Cát Bà", "Phú Quốc", "Côn Đảo", "Lý Sơn"], answer: 1 },
  { cat: "Địa lý", q: "Thủ đô của Úc (Australia) là gì?", options: ["Sydney", "Melbourne", "Canberra", "Perth"], answer: 2 },
  { cat: "Địa lý", q: "Châu lục nào có diện tích lớn nhất?", options: ["Châu Phi", "Châu Á", "Châu Mỹ", "Châu Âu"], answer: 1 },
  { cat: "Địa lý", q: "Việt Nam tiếp giáp với bao nhiêu quốc gia trên đất liền?", options: ["2", "3", "4", "5"], answer: 1 },
  { cat: "Địa lý", q: "Con sông nào chảy qua trung tâm thành phố Đà Nẵng?", options: ["Sông Hương", "Sông Hàn", "Sông Thu Bồn", "Sông Lam"], answer: 1 },
  { cat: "Địa lý", q: "Thủ đô của Hàn Quốc là gì?", options: ["Busan", "Incheon", "Seoul", "Daegu"], answer: 2 },
  { cat: "Địa lý", q: "Hồ nước ngọt sâu nhất thế giới là hồ nào?", options: ["Victoria", "Baikal", "Superior", "Tanganyika"], answer: 1 },
  { cat: "Địa lý", q: "Quần đảo nào thuộc địa phận tỉnh Khánh Hòa?", options: ["Trường Sa", "Hoàng Sa", "Côn Đảo", "Thổ Chu"], answer: 0 },
  { cat: "Địa lý", q: "Nước nào được gọi là xứ sở lá phong?", options: ["Mỹ", "Anh", "Canada", "New Zealand"], answer: 2 },
  { cat: "Địa lý", q: "Thủ đô của Thái Lan là gì?", options: ["Chiang Mai", "Phuket", "Bangkok", "Pattaya"], answer: 2 },
  { cat: "Địa lý", q: "Đường xích đạo đi qua bao nhiêu châu lục?", options: ["2", "3", "4", "5"], answer: 1 },
  { cat: "Địa lý", q: "Đèo Hải Vân nằm giữa ranh giới hai địa phương nào?", options: ["Huế & Đà Nẵng", "Quảng Trị & Huế", "Đà Nẵng & Quảng Nam", "Nghệ An & Hà Tĩnh"], answer: 0 },
  { cat: "Địa lý", q: "Thủ đô của Ý (Italy) là gì?", options: ["Milan", "Venice", "Rome", "Florence"], answer: 2 },
  { cat: "Địa lý", q: "Dòng sông nào nổi tiếng với đồng bằng màu mỡ bậc nhất ở miền Nam Việt Nam?", options: ["Sông Hồng", "Sông Mã", "Sông Cửu Long", "Sông Đồng Nai"], answer: 2 },
  { cat: "Địa lý", q: "Tỉnh nào nằm ở cực Nam trên đất liền của Việt Nam?", options: ["Cà Mau", "Rạch Giá", "Hà Tiên", "Bạc Liêu"], answer: 0 },
  { cat: "Địa lý", q: "Quốc gia nào có nhiều múi giờ nhất (tính cả lãnh thổ hải ngoại)?", options: ["Nga", "Mỹ", "Pháp", "Canada"], answer: 2 },
  { cat: "Địa lý", q: "Ngọn thác nào lớn bậc nhất Đông Nam Á nằm ở Cao Bằng?", options: ["Thác Pongour", "Thác Bản Giốc", "Thác Datanla", "Thác Dray Nur"], answer: 1 },
  { cat: "Địa lý", q: "Rừng mưa nhiệt đới Amazon chủ yếu nằm ở quốc gia nào?", options: ["Peru", "Colombia", "Brazil", "Argentina"], answer: 2 },

  // Lịch sử VN (30)
  { cat: "Lịch sử VN", q: "Ai là người lãnh đạo trận Bạch Đằng năm 938?", options: ["Lê Hoàn", "Ngô Quyền", "Trần Hưng Đạo", "Lý Thường Kiệt"], answer: 1 },
  { cat: "Lịch sử VN", q: "Nhà Lý dời đô về Thăng Long vào năm nào?", options: ["968", "1009", "1010", "1075"], answer: 2 },
  { cat: "Lịch sử VN", q: "Chiến thắng Điện Biên Phủ diễn ra vào năm nào?", options: ["1945", "1950", "1954", "1975"], answer: 2 },
  { cat: "Lịch sử VN", q: "Tác giả của bài thơ 'Nam quốc sơn hà' thường được gắn với vị tướng nào?", options: ["Lý Thường Kiệt", "Trần Quang Khải", "Nguyễn Trãi", "Phạm Ngũ Lão"], answer: 0 },
  { cat: "Lịch sử VN", q: "Ai là tác giả của 'Bình Ngô đại cáo'?", options: ["Nguyễn Du", "Nguyễn Trãi", "Lê Lợi", "Trần Nhân Tông"], answer: 1 },
  { cat: "Lịch sử VN", q: "Chủ tịch Hồ Chí Minh đọc Tuyên ngôn Độc lập tại đâu?", options: ["Phủ Chủ tịch", "Quảng trường Ba Đình", "Nhà hát Lớn", "Cột cờ Hà Nội"], answer: 1 },
  { cat: "Lịch sử VN", q: "Vị vua nào đặt quốc hiệu nước ta là Đại Cồ Việt?", options: ["Ngô Quyền", "Đinh Bộ Lĩnh", "Lê Hoàn", "Lý Thái Tổ"], answer: 1 },
  { cat: "Lịch sử VN", q: "Cuộc khởi nghĩa Hai Bà Trưng nổ ra vào năm nào?", options: ["Năm 40", "Năm 248", "Năm 542", "Năm 905"], answer: 0 },
  { cat: "Lịch sử VN", q: "Trận Rạch Gầm – Xoài Mút gắn với tên tuổi vị anh hùng nào?", options: ["Quang Trung", "Lê Lợi", "Trần Quốc Toản", "Phan Bội Châu"], answer: 0 },
  { cat: "Lịch sử VN", q: "Triều đại phong kiến cuối cùng của Việt Nam là triều đại nào?", options: ["Nhà Lê", "Nhà Tây Sơn", "Nhà Nguyễn", "Nhà Mạc"], answer: 2 },
  { cat: "Lịch sử VN", q: "Kinh đô của nước Âu Lạc thời An Dương Vương là ở đâu?", options: ["Hoa Lư", "Cổ Loa", "Phú Xuân", "Lam Kinh"], answer: 1 },
  { cat: "Lịch sử VN", q: "Ai là người đề ra 'Hịch tướng sĩ'?", options: ["Trần Hưng Đạo", "Lý Thường Kiệt", "Nguyễn Huệ", "Lê Thánh Tông"], answer: 0 },
  { cat: "Lịch sử VN", q: "Văn Miếu – Quốc Tử Giám được xây dựng dưới triều đại nào?", options: ["Nhà Ngô", "Nhà Đinh", "Nhà Lý", "Nhà Trần"], answer: 2 },
  { cat: "Lịch sử VN", q: "Ai là vị vua đầu tiên mở đầu triều đại nhà Trần?", options: ["Trần Cảnh (Trần Thái Tông)", "Trần Nhân Tông", "Trần Hưng Đạo", "Trần Anh Tông"], answer: 0 },
  { cat: "Lịch sử VN", q: "Hội nghị Diên Hồng diễn ra vào thời nào?", options: ["Nhà Lý", "Nhà Trần", "Nhà Lê sơ", "Nhà Tây Sơn"], answer: 1 },
  { cat: "Lịch sử VN", q: "Người anh hùng tuổi thiếu niên bóp nát quả cam là ai?", options: ["Lý Tự Trọng", "Kim Đồng", "Trần Quốc Toản", "Nguyễn Bá Ngọc"], answer: 2 },
  { cat: "Lịch sử VN", q: "Quốc hiệu 'Việt Nam' lần đầu được sử dụng chính thức dưới triều vua nào?", options: ["Gia Long", "Minh Mạng", "Quang Trung", "Tự Đức"], answer: 0 },
  { cat: "Lịch sử VN", q: "Phong trào Cần Vương do vị vua nào phát động?", options: ["Vua Tự Đức", "Vua Hàm Nghi", "Vua Thành Thái", "Vua Duy Tân"], answer: 1 },
  { cat: "Lịch sử VN", q: "Trận Ngọc Hồi – Đống Đa diễn ra vào mùa xuân năm nào?", options: ["1771", "1785", "1789", "1802"], answer: 2 },
  { cat: "Lịch sử VN", q: "Chiến dịch Hồ Chí Minh giải phóng miền Nam kết thúc ngày nào?", options: ["19/5/1975", "30/4/1975", "2/9/1975", "7/5/1954"], answer: 1 },
  { cat: "Lịch sử VN", q: "Ai là nữ tướng lãnh đạo cuộc khởi nghĩa năm 248 tại Thanh Hóa?", options: ["Trưng Trắc", "Bà Triệu", "Bùi Thị Xuân", "Nguyễn Thị Minh Khai"], answer: 1 },
  { cat: "Lịch sử VN", q: "Nhà Hồ từng đặt kinh đô tại đâu?", options: ["Cổ Loa", "Tây Đô (Thanh Hóa)", "Hoa Lư", "Phố Hiến"], answer: 1 },
  { cat: "Lịch sử VN", q: "Hiệp định Geneva về Đông Dương được ký vào năm nào?", options: ["1946", "1954", "1968", "1973"], answer: 1 },
  { cat: "Lịch sử VN", q: "Lê Lợi dựng cờ khởi nghĩa tại vùng đất nào?", options: ["Lam Sơn", "Bãi Sậy", "Yên Thế", "Hương Khê"], answer: 0 },
  { cat: "Lịch sử VN", q: "Trống đồng nổi tiếng nhất thời Hùng Vương mang tên gì?", options: ["Đông Sơn", "Ngọc Lũ", "Bát Tràng", "Cổ Loa"], answer: 1 },
  { cat: "Lịch sử VN", q: "Vị trạng nguyên nào nổi tiếng thông minh, được mệnh danh là Trạng Trình?", options: ["Lương Thế Vinh", "Mạc Đĩnh Chi", "Nguyễn Bỉnh Khiêm", "Nguyễn Hiền"], answer: 2 },
  { cat: "Lịch sử VN", q: "Ai sáng lập vương triều Tiền Lê?", options: ["Lê Lợi", "Lê Hoàn", "Lê Thánh Tông", "Đinh Bộ Lĩnh"], answer: 1 },
  { cat: "Lịch sử VN", q: "Chùa Một Cột ở Hà Nội được xây dựng dưới thời vua nào?", options: ["Lý Thái Tổ", "Lý Thái Tông", "Lý Nhân Tông", "Trần Thái Tông"], answer: 1 },
  { cat: "Lịch sử VN", q: "Nhà nước đầu tiên trong lịch sử Việt Nam là gì?", options: ["Âu Lạc", "Văn Lang", "Đại Việt", "Vạn Xuân"], answer: 1 },
  { cat: "Lịch sử VN", q: "Hội nghị hợp nhất thành lập Đảng Cộng sản Việt Nam diễn ra năm nào?", options: ["1925", "1929", "1930", "1941"], answer: 2 },

  // Văn hóa & Đời sống (30)
  { cat: "Văn hóa & Đời sống", q: "Tác phẩm 'Truyện Kiều' là của đại thi hào nào?", options: ["Hồ Xuân Hương", "Nguyễn Du", "Nguyễn Khuyến", "Bà Huyện Thanh Quan"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Món ăn nào thường đi kèm nước mắm pha, bún tươi và rau sống, nổi tiếng của Hà Nội?", options: ["Bún bò Huế", "Bún chả", "Mì Quảng", "Hủ tiếu"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Tết Trung thu diễn ra vào ngày nào âm lịch?", options: ["Mùng 5/5", "Rằm tháng 7", "Rằm tháng 8", "Mùng 1/1"], answer: 2 },
  { cat: "Văn hóa & Đời sống", q: "Nhạc cụ truyền thống nào chỉ có một dây?", options: ["Đàn tranh", "Đàn bầu", "Đàn nhị", "Đàn tỳ bà"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Ngày Nhà giáo Việt Nam là ngày nào?", options: ["20/10", "19/11", "20/11", "8/3"], answer: 2 },
  { cat: "Văn hóa & Đời sống", q: "Cà phê sữa đá truyền thống của Việt Nam thường pha bằng dụng cụ gì?", options: ["Ấm Moka", "Phin", "Máy ép", "Bình siphon"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Con giáp nào đứng thứ 4 trong 12 con giáp Việt Nam?", options: ["Dần", "Mão", "Thìn", "Tỵ"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Bánh chưng truyền thống có hình gì tượng trưng cho đất?", options: ["Hình tròn", "Hình vuông", "Hình tam giác", "Hình lục giác"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Lễ hội Gióng được tổ chức để tưởng nhớ ai?", options: ["Sơn Tinh", "Thánh Gióng", "Mai An Tiêm", "Chử Đồng Tử"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Đất nước nào nổi tiếng với điệu nhảy Flamenco?", options: ["Bồ Đào Nha", "Tây Ban Nha", "Argentina", "Brazil"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Bức tranh 'Mona Lisa' là kiệt tác của họa sĩ nào?", options: ["Van Gogh", "Picasso", "Leonardo da Vinci", "Michelangelo"], answer: 2 },
  { cat: "Văn hóa & Đời sống", q: "Mùa nào ở miền Bắc Việt Nam có hoa sữa nở rộ và cốm làng Vòng?", options: ["Mùa xuân", "Mùa hạ", "Mùa thu", "Mùa đông"], answer: 2 },
  { cat: "Văn hóa & Đời sống", q: "Loại hình nghệ thuật nào sử dụng những con rối biểu diễn trên mặt nước?", options: ["Tuồng", "Chèo", "Múa rối nước", "Cải lương"], answer: 2 },
  { cat: "Văn hóa & Đời sống", q: "Ngày Quốc tế Phụ nữ là ngày nào?", options: ["8/3", "20/10", "1/6", "14/2"], answer: 0 },
  { cat: "Văn hóa & Đời sống", q: "Trang phục truyền thống nổi tiếng của Nhật Bản là gì?", options: ["Hanbok", "Kimono", "Sari", "Áo dài"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Món phở thường được ăn kèm nhiều nhất với gia vị gì?", options: ["Tương cà", "Chanh, ớt, hành", "Bơ", "Phô mai"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Ngôi sao trên Quốc kỳ Việt Nam có bao nhiêu cánh?", options: ["4", "5", "6", "8"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Hội An nổi tiếng với hình ảnh đặc trưng nào vào buổi tối?", options: ["Đèn lồng", "Băng đăng", "Pháo bông tuyết", "Tàu điện ngầm"], answer: 0 },
  { cat: "Văn hóa & Đời sống", q: "Bánh mì Việt Nam ảnh hưởng từ loại bánh của nước nào?", options: ["Ý", "Pháp", "Anh", "Tây Ban Nha"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Món Mì Quảng là đặc sản của tỉnh/thành nào?", options: ["Quảng Bình", "Quảng Trị", "Quảng Nam & Đà Nẵng", "Quảng Ninh"], answer: 2 },
  { cat: "Văn hóa & Đời sống", q: "Trà đạo là nét văn hóa đặc trưng của quốc gia nào?", options: ["Trung Quốc", "Nhật Bản", "Hàn Quốc", "Ấn Độ"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Hoa nào thường được chọn làm biểu tượng của Tết miền Bắc?", options: ["Hoa mai", "Hoa đào", "Hoa hướng dương", "Hoa sen"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Nước nào sản xuất phô mai Parmigiano và bánh Pizza truyền thống?", options: ["Pháp", "Ý", "Đức", "Hy Lạp"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Tác giả truyện thiếu nhi 'Dế Mèn phiêu lưu ký' là ai?", options: ["Nguyễn Nhật Ánh", "Tô Hoài", "Nam Cao", "Vũ Trọng Phụng"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Tác phẩm 'Cho tôi xin một vé đi tuổi thơ' của nhà văn nào?", options: ["Nguyễn Ngọc Tư", "Nguyễn Nhật Ánh", "Tô Hoài", "Thạch Lam"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Cồng chiêng Tây Nguyên là Di sản văn hóa phi vật thể của nước nào?", options: ["Thái Lan", "Lào", "Việt Nam", "Campuchia"], answer: 2 },
  { cat: "Văn hóa & Đời sống", q: "Ngày 10 tháng 3 âm lịch hằng năm là ngày lễ nào?", options: ["Tết Hàn thực", "Giỗ Tổ Hùng Vương", "Lễ Vu Lan", "Tết Đoan Ngọ"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Loại quả nào thường xuất hiện trong mâm ngũ quả miền Nam với ý nghĩa 'Cầu - Dừa - Đủ - Xoài'?", options: ["Mãng cầu", "Lựu", "Nho", "Táo"], answer: 0 },
  { cat: "Văn hóa & Đời sống", q: "Cố đô Huế gắn liền với dòng sông thơ mộng nào?", options: ["Sông Hàn", "Sông Hương", "Sông Tiền", "Sông Cầu"], answer: 1 },
  { cat: "Văn hóa & Đời sống", q: "Quốc hoa không chính thức nhưng gắn bó nhất với văn hóa Việt Nam là hoa gì?", options: ["Hoa hồng", "Hoa sen", "Hoa cúc", "Hoa lan"], answer: 1 },

  // Công nghệ (30)
  { cat: "Công nghệ", q: "Chữ 'HTTP' là viết tắt của cụm từ nào?", options: ["HyperText Transfer Protocol", "High Tech Text Process", "Host Transfer Tool Page", "Hyper Terminal Time Port"], answer: 0 },
  { cat: "Công nghệ", q: "Hệ điều hành Android được phát triển dựa trên nhân (kernel) nào?", options: ["Windows NT", "Linux", "BSD", "DOS"], answer: 1 },
  { cat: "Công nghệ", q: "Một byte (Byte) gồm bao nhiêu bit?", options: ["4 bit", "8 bit", "16 bit", "32 bit"], answer: 1 },
  { cat: "Công nghệ", q: "Ai là người sáng lập Microsoft cùng Paul Allen?", options: ["Steve Jobs", "Bill Gates", "Elon Musk", "Mark Zuckerberg"], answer: 1 },
  { cat: "Công nghệ", q: "Ngôn ngữ nào được dùng chủ yếu để định dạng giao diện (style) trang web?", options: ["HTML", "CSS", "SQL", "Python"], answer: 1 },
  { cat: "Công nghệ", q: "Thiết bị nào được ví là 'bộ não' xử lý tính toán của máy tính?", options: ["RAM", "SSD", "CPU", "PSU"], answer: 2 },
  { cat: "Công nghệ", q: "Mã trạng thái HTTP nào nghĩa là 'Không tìm thấy trang'?", options: ["200", "301", "404", "500"], answer: 2 },
  { cat: "Công nghệ", q: "USB là viết tắt của cụm từ nào?", options: ["Universal Serial Bus", "Unified System Bridge", "Ultra Speed Backup", "User Storage Block"], answer: 0 },
  { cat: "Công nghệ", q: "Nền tảng GitHub sử dụng hệ thống quản lý phiên bản nào?", options: ["SVN", "Git", "Mercurial", "CVS"], answer: 1 },
  { cat: "Công nghệ", q: "Cơ sở dữ liệu SQLite lưu dữ liệu theo mô hình nào?", options: ["Đồ thị", "Quan hệ (bảng)", "Key-Value thuần", "Blockchain"], answer: 1 },
  { cat: "Công nghệ", q: "Phím tắt phổ biến để hoàn tác (Undo) trên Windows là gì?", options: ["Ctrl + C", "Ctrl + V", "Ctrl + Z", "Ctrl + Y"], answer: 2 },
  { cat: "Công nghệ", q: "DNS có nhiệm vụ chính là gì trên Internet?", options: ["Nén ảnh", "Dịch tên miền sang địa chỉ IP", "Chặn virus", "Tăng tốc CPU"], answer: 1 },
  { cat: "Công nghệ", q: "Định dạng ảnh nào hỗ trợ nền trong suốt (alpha channel)?", options: ["JPEG", "BMP", "PNG", "TIFF không alpha"], answer: 2 },
  { cat: "Công nghệ", q: "Wi-Fi hiện đại hoạt động phổ biến trên hai băng tần nào?", options: ["1 GHz & 2 GHz", "2.4 GHz & 5 GHz", "900 MHz & 1800 MHz", "10 GHz & 20 GHz"], answer: 1 },
  { cat: "Công nghệ", q: "Bộ nhớ RAM khác ổ cứng SSD ở điểm cốt lõi nào?", options: ["Chậm hơn SSD", "Mất dữ liệu khi tắt nguồn", "Lưu lâu dài hơn", "Không gắn được trên PC"], answer: 1 },
  { cat: "Công nghệ", q: "Cổng HTTPS mặc định sử dụng port nào?", options: ["22", "80", "443", "8080"], answer: 2 },
  { cat: "Công nghệ", q: "Ngôn ngữ nào thường được chạy trực tiếp trong mọi trình duyệt web?", options: ["Java", "JavaScript", "C++", "Swift"], answer: 1 },
  { cat: "Công nghệ", q: "JSON dùng ký tự nào để biểu diễn một đối tượng (object)?", options: ["[ ]", "{ }", "( )", "< >"], answer: 1 },
  { cat: "Công nghệ", q: "QR Code có thể lưu trữ thông tin theo mấy chiều?", options: ["1 chiều", "2 chiều", "3 chiều", "4 chiều"], answer: 1 },
  { cat: "Công nghệ", q: "Bluetooth đặt theo tên của ai?", options: ["Nhà toán học Hy Lạp", "Vị vua Đan Mạch cổ", "Kỹ sư người Mỹ", "Một loại vi mạch"], answer: 1 },
  { cat: "Công nghệ", q: "Đơn vị 1 GB theo chuẩn nhị phân thường quy đổi gần bằng bao nhiêu MB?", options: ["100 MB", "512 MB", "1024 MB", "2048 MB"], answer: 2 },
  { cat: "Công nghệ", q: "HTML dùng thẻ nào để tạo đường dẫn liên kết (hyperlink)?", options: ["<p>", "<a>", "<img>", "<div>"], answer: 1 },
  { cat: "Công nghệ", q: "Hệ thống định vị toàn cầu phổ biến nhất trên điện thoại tên là gì?", options: ["NFC", "GPS", "VPN", "LAN"], answer: 1 },
  { cat: "Công nghệ", q: "Công nghệ NFC thường dùng cho việc gì?", options: ["Truyền video 8K", "Thanh toán chạm / đọc thẻ gần", "Gọi vệ tinh", "Tải file 100GB"], answer: 1 },
  { cat: "Công nghệ", q: "Ngôn ngữ Kotlin thường dùng để phát triển ứng dụng cho nền tảng nào?", options: ["Android", "macOS thuần", "BIOS", "PlayStation"], answer: 0 },
  { cat: "Công nghệ", q: "Mã trạng thái HTTP 500 biểu thị điều gì?", options: ["Thành công", "Chưa đăng nhập", "Lỗi máy chủ nội bộ", "Chuyển hướng"], answer: 2 },
  { cat: "Công nghệ", q: "Biểu tượng chú chim cánh cụt Tux đại diện cho hệ điều hành nào?", options: ["macOS", "Windows", "Linux", "ChromeOS"], answer: 2 },
  { cat: "Công nghệ", q: "Chức năng chính của VPN là gì?", options: ["Tăng dung lượng pin", "Mã hóa đường truyền & ẩn IP", "Chỉnh sửa ảnh", "Quét mã QR"], answer: 1 },
  { cat: "Công nghệ", q: "Tần số quét màn hình 120Hz nghĩa là gì?", options: ["120 pixel ngang", "Làm mới 120 khung hình/giây", "Độ sáng 120 nits", "Nặng 120 gam"], answer: 1 },
  { cat: "Công nghệ", q: "WebSocket khác HTTP polling truyền thống ở điểm nào?", options: ["Chỉ gửi được ảnh", "Kết nối 2 chiều thời gian thực", "Không dùng mạng", "Chỉ chạy ban ngày"], answer: 1 },

  // Thể thao & Giải trí (30)
  { cat: "Thể thao & Giải trí", q: "Một trận bóng đá tiêu chuẩn có thời lượng chính thức là bao nhiêu phút?", options: ["60 phút", "80 phút", "90 phút", "100 phút"], answer: 2 },
  { cat: "Thể thao & Giải trí", q: "Môn thể thao nào được mệnh danh là 'Môn thể thao vua'?", options: ["Bóng rổ", "Quần vợt", "Bóng đá", "Cầu lông"], answer: 2 },
  { cat: "Thể thao & Giải trí", q: "Mỗi đội bóng đá thi đấu chính thức trên sân có bao nhiêu cầu thủ?", options: ["9", "10", "11", "12"], answer: 2 },
  { cat: "Thể thao & Giải trí", q: "Đội tuyển nào vô địch World Cup 2022?", options: ["Pháp", "Brazil", "Argentina", "Croatia"], answer: 2 },
  { cat: "Thể thao & Giải trí", q: "Một ván cờ vua bắt đầu có tổng cộng bao nhiêu quân cờ trên bàn?", options: ["16", "24", "32", "36"], answer: 2 },
  { cat: "Thể thao & Giải trí", q: "Cầu lông được đánh bằng vật gì?", options: ["Quả bóng cao su", "Quả cầu lông", "Đĩa nhựa", "Bóng nỉ"], answer: 1 },
  { cat: "Thể thao & Giải trí", q: "Giải bóng đá cấp đội tuyển Đông Nam Á nổi tiếng mang tên gì?", options: ["Copa America", "AFF Cup / ASEAN Cup", "Euro", "Champions League"], answer: 1 },
  { cat: "Thể thao & Giải trí", q: "Chiều cao tiêu chuẩn của rổ trong bóng rổ là khoảng bao nhiêu?", options: ["2,5 m", "3,05 m", "3,5 m", "4,0 m"], answer: 1 },
  { cat: "Thể thao & Giải trí", q: "Biểu tượng Olympic gồm bao nhiêu vòng tròn đan xen?", options: ["4", "5", "6", "7"], answer: 1 },
  { cat: "Thể thao & Giải trí", q: "Quốc gia nào lần đầu đăng cai Thế vận hội Olympic hiện đại năm 1896?", options: ["Pháp", "Anh", "Hy Lạp", "Ý"], answer: 2 },
  { cat: "Thể thao & Giải trí", q: "Loạt phim hoạt hình 'Doraemon' có xuất xứ từ quốc gia nào?", options: ["Hàn Quốc", "Nhật Bản", "Trung Quốc", "Mỹ"], answer: 1 },
  { cat: "Thể thao & Giải trí", q: "Trong phim hoạt hình One Piece, thuyền trưởng băng Mũ Rơm là ai?", options: ["Zoro", "Sanji", "Luffy", "Nami"], answer: 2 },
  { cat: "Thể thao & Giải trí", q: "Trong cờ tướng, quân nào có thể đi chéo 1 ô trong cung?", options: ["Tốt", "Sĩ", "Pháo", "Mã"], answer: 1 },
  { cat: "Thể thao & Giải trí", q: "Môn chạy Marathon tiêu chuẩn dài khoảng bao nhiêu km?", options: ["21,1 km", "35 km", "42,195 km", "50 km"], answer: 2 },
  { cat: "Thể thao & Giải trí", q: "Cây đàn piano tiêu chuẩn có bao nhiêu phím?", options: ["66", "76", "88", "96"], answer: 2 },
  { cat: "Thể thao & Giải trí", q: "Một nốt nhạc tròn thường dài bằng bao nhiêu phách trong nhịp 4/4?", options: ["1", "2", "3", "4"], answer: 3 },
  { cat: "Thể thao & Giải trí", q: "Hãng phim Studio Ghibli nổi tiếng với bộ phim nào?", options: ["Vùng đất linh hồn", "Vua sư tử", "Shrek", "Minions"], answer: 0 },
  { cat: "Thể thao & Giải trí", q: "Vũ khí đặc trưng của nhân vật Thor trong vũ trụ Marvel là gì?", options: ["Khiên Vibranium", "Búa Mjolnir", "Găng tay Vô cực", "Cung tên"], answer: 1 },
  { cat: "Thể thao & Giải trí", q: "Quốc gia nào nổi tiếng với giải đấu bóng rổ NBA?", options: ["Anh", "Tây Ban Nha", "Hoa Kỳ", "Úc"], answer: 2 },
  { cat: "Thể thao & Giải trí", q: "Trong bóng chuyền, mỗi đội có bao nhiêu người trên sân thi đấu?", options: ["5", "6", "7", "8"], answer: 1 },
  { cat: "Thể thao & Giải trí", q: "Trong bộ bài Tây 52 lá có bao nhiêu chất?", options: ["2", "3", "4", "5"], answer: 2 },
  { cat: "Thể thao & Giải trí", q: "Giải Grand Slam nào được thi đấu trên mặt sân đất nện?", options: ["Wimbledon", "Roland Garros", "US Open", "Australian Open"], answer: 1 },
  { cat: "Thể thao & Giải trí", q: "Ai là tác giả bộ truyện Harry Potter?", options: ["J.R.R. Tolkien", "J.K. Rowling", "George R.R. Martin", "Roald Dahl"], answer: 1 },
  { cat: "Thể thao & Giải trí", q: "Môn eSports nào nổi tiếng với 5v5 bắn súng đặt bom 'Spike'?", options: ["Valorant", "TFT", "Fifa Online", "Roblox"], answer: 0 },
  { cat: "Thể thao & Giải trí", q: "Trong cờ vua, quân nào duy nhất có thể nhảy qua đầu quân khác?", options: ["Xe", "Tượng", "Mã", "Hậu"], answer: 2 },
  { cat: "Thể thao & Giải trí", q: "Phim điện ảnh hoạt hình nào có nhân vật Woody và Buzz Lightyear?", options: ["Toy Story", "Cars", "Coco", "Inside Out"], answer: 0 },
  { cat: "Thể thao & Giải trí", q: "SEA Games được tổ chức mấy năm một lần?", options: ["1 năm", "2 năm", "3 năm", "4 năm"], answer: 1 },
  { cat: "Thể thao & Giải trí", q: "Đội tuyển Việt Nam từng vô địch AFF Cup năm nào dưới thời HLV Park Hang-seo?", options: ["2016", "2018", "2020", "2022"], answer: 1 },
  { cat: "Thể thao & Giải trí", q: "Thể loại nhạc K-Pop đến từ quốc gia nào?", options: ["Nhật Bản", "Hàn Quốc", "Thái Lan", "Singapore"], answer: 1 },
  { cat: "Thể thao & Giải trí", q: "Trong trò chơi Minecraft, quái vật màu xanh lá cây hay phát nổ tên gì?", options: ["Zombie", "Creeper", "Enderman", "Skeleton"], answer: 1 },

  // Đố mẹo (30)
  { cat: "Đố mẹo", q: "Cái gì càng rửa càng bẩn?", options: ["Quần áo", "Nước", "Chén bát", "Khăn mặt"], answer: 1 },
  { cat: "Đố mẹo", q: "Cái gì có cổ nhưng không có miệng?", options: ["Cái chai", "Con gà", "Người máy", "Bức tượng"], answer: 0 },
  { cat: "Đố mẹo", q: "Con gì mang được cả miếng gỗ lớn nhưng không mang nổi viên sỏi?", options: ["Con kiến", "Con voi", "Con sông", "Con trâu"], answer: 2 },
  { cat: "Đố mẹo", q: "Tháng nào ngắn nhất trong năm?", options: ["Tháng 1", "Tháng 2", "Tháng 4", "Tháng 12"], answer: 1 },
  { cat: "Đố mẹo", q: "Một năm có bao nhiêu tháng có 28 ngày?", options: ["1", "6", "11", "12"], answer: 3 },
  { cat: "Đố mẹo", q: "Cái gì tay trái cầm được nhưng tay phải không bao giờ cầm được?", options: ["Cái muỗng", "Khuỷu tay phải", "Cái bút", "Quyển sách"], answer: 1 },
  { cat: "Đố mẹo", q: "Con gì đi đứng ngồi nằm đều không có chân?", options: ["Con rắn", "Con mèo", "Con cá", "Con vịt"], answer: 0 },
  { cat: "Đố mẹo", q: "Cái gì bạn không thể ăn vào bữa sáng?", options: ["Phở", "Cơm trưa và tối", "Bánh mì", "Trứng ốp la"], answer: 1 },
  { cat: "Đố mẹo", q: "Nếu bạn vượt qua người đứng thứ hai trong cuộc đua, bạn đứng thứ mấy?", options: ["Thứ nhất", "Thứ hai", "Thứ ba", "Thứ tư"], answer: 1 },
  { cat: "Đố mẹo", q: "Cái gì có nhiều răng nhưng không thể cắn?", options: ["Cá sấu", "Cái lược", "Bánh răng", "Cả cái lược và cái cưa"], answer: 1 },
  { cat: "Đố mẹo", q: "Càng cất đi càng to, lấy ra càng nhỏ — là cái gì?", options: ["Bánh kem", "Cái hố", "Tiền tiết kiệm", "Cái túi"], answer: 1 },
  { cat: "Đố mẹo", q: "Lịch nào dài nhất?", options: ["Lịch treo tường", "Lịch vạn niên", "Lịch sử", "Lịch để bàn"], answer: 2 },
  { cat: "Đố mẹo", q: "Xã nào đông nhất?", options: ["Xã Mỹ", "Xã hội", "Xã Đàn", "Xã An Bình"], answer: 1 },
  { cat: "Đố mẹo", q: "Quần nào rộng nhất?", options: ["Quần jean", "Quần đảo", "Quần thể", "Quần ống rộng"], answer: 1 },
  { cat: "Đố mẹo", q: "Bệnh gì bác sĩ bó tay?", options: ["Cảm cúm", "Đau răng", "Gãy tay", "Đau đầu"], answer: 2 },
  { cat: "Đố mẹo", q: "Sở thú bị cháy, con gì chạy ra đầu tiên?", options: ["Con hổ", "Con khỉ", "Con người", "Con voi"], answer: 2 },
  { cat: "Đố mẹo", q: "Con đường dài nhất là đường nào?", options: ["Đường cao tốc", "Đường đời", "Đường sắt", "Đường biển"], answer: 1 },
  { cat: "Đố mẹo", q: "Cái gì càng kéo càng ngắn?", options: ["Dây chun", "Điếu thuốc", "Sợi len", "Tóc"], answer: 1 },
  { cat: "Đố mẹo", q: "Nắng ba năm tôi không bỏ bạn, mưa một ngày sao bạn bỏ tôi — là cái gì?", options: ["Cái ô", "Cái bóng", "Áo mưa", "Đôi giày"], answer: 1 },
  { cat: "Đố mẹo", q: "Con gì đập thì sống, không đập thì chết?", options: ["Con muỗi", "Con tim", "Con cá", "Con dế"], answer: 1 },
  { cat: "Đố mẹo", q: "Thứ gì mua để ăn nhưng không bao giờ ăn?", options: ["Đũa", "Kẹo", "Bánh", "Trà sữa"], answer: 0 },
  { cat: "Đố mẹo", q: "Cái gì vỡ ngay khi bạn gọi tên nó?", options: ["Thủy tinh", "Sự im lặng", "Cái gương", "Bong bóng"], answer: 1 },
  { cat: "Đố mẹo", q: "Con vật nào có cánh nhưng lại không biết bay và rất giỏi bơi?", options: ["Chim đại bàng", "Chim én", "Chim cánh cụt", "Con dơi"], answer: 2 },
  { cat: "Đố mẹo", q: "Thứ gì gọi là 'nước' nhưng không ai uống được?", options: ["Nước dừa", "Nước cam", "Nước cờ", "Nước suối"], answer: 2 },
  { cat: "Đố mẹo", q: "Một cân sắt và một cân bông, cái nào nặng hơn?", options: ["Sắt", "Bông", "Bằng nhau", "Tùy thời tiết"], answer: 2 },
  { cat: "Đố mẹo", q: "Gà trống đẻ trứng ở trên mái nhà hình tam giác, trứng lăn về phía nào?", options: ["Trái", "Phải", "Gà trống không đẻ trứng", "Không lăn"], answer: 2 },
  { cat: "Đố mẹo", q: "Cái gì đi lên nhưng không bao giờ đi xuống?", options: ["Giá xăng", "Cầu thang", "Tuổi tác", "Thang máy"], answer: 2 },
  { cat: "Đố mẹo", q: "Cái gì có kim mà không thể khâu vá?", options: ["Máy may", "Đồng hồ", "Con nhím", "Cây xương rồng"], answer: 1 },
  { cat: "Đố mẹo", q: "Loại tàu nào không bao giờ đi trên biển hay đường ray?", options: ["Tàu ngầm", "Tàu hũ", "Tàu thủy", "Tàu cao tốc"], answer: 1 },
  { cat: "Đố mẹo", q: "Cái gì càng lau càng ướt?", options: ["Sàn nhà", "Cái khăn lau", "Mặt kính", "Bàn ăn"], answer: 1 }
];

export const DRAW_WORDS_BANK = [
  // Động vật (22)
  { cat: "Động vật", word: "con mèo" }, { cat: "Động vật", word: "con chó" },
  { cat: "Động vật", word: "con voi" }, { cat: "Động vật", word: "hươu cao cổ" },
  { cat: "Động vật", word: "con thỏ" }, { cat: "Động vật", word: "con gấu" },
  { cat: "Động vật", word: "con cá" }, { cat: "Động vật", word: "cá mập" },
  { cat: "Động vật", word: "cá voi" }, { cat: "Động vật", word: "bạch tuộc" },
  { cat: "Động vật", word: "chim cánh cụt" }, { cat: "Động vật", word: "con vịt" },
  { cat: "Động vật", word: "con gà" }, { cat: "Động vật", word: "con rắn" },
  { cat: "Động vật", word: "con rùa" }, { cat: "Động vật", word: "con ếch" },
  { cat: "Động vật", word: "con bướm" }, { cat: "Động vật", word: "con ong" },
  { cat: "Động vật", word: "con cua" }, { cat: "Động vật", word: "khủng long" },
  { cat: "Động vật", word: "sư tử" }, { cat: "Động vật", word: "con khỉ" },

  // Đồ ăn (22)
  { cat: "Đồ ăn", word: "bánh mì" }, { cat: "Đồ ăn", word: "tô phở" },
  { cat: "Đồ ăn", word: "bánh chưng" }, { cat: "Đồ ăn", word: "trà sữa" },
  { cat: "Đồ ăn", word: "ly cà phê" }, { cat: "Đồ ăn", word: "pizza" },
  { cat: "Đồ ăn", word: "kem que" }, { cat: "Đồ ăn", word: "bánh kem" },
  { cat: "Đồ ăn", word: "trứng ốp la" }, { cat: "Đồ ăn", word: "quả chuối" },
  { cat: "Đồ ăn", word: "quả táo" }, { cat: "Đồ ăn", word: "dưa hấu" },
  { cat: "Đồ ăn", word: "quả dứa" }, { cat: "Đồ ăn", word: "quả dâu" },
  { cat: "Đồ ăn", word: "chùm nho" }, { cat: "Đồ ăn", word: "quả dừa" },
  { cat: "Đồ ăn", word: "bắp ngô" }, { cat: "Đồ ăn", word: "cà rốt" },
  { cat: "Đồ ăn", word: "hamburger" }, { cat: "Đồ ăn", word: "sushi" },
  { cat: "Đồ ăn", word: "cây kẹo" }, { cat: "Đồ ăn", word: "nồi lẩu" },

  // Đồ vật (24)
  { cat: "Đồ vật", word: "điện thoại" }, { cat: "Đồ vật", word: "máy tính" },
  { cat: "Đồ vật", word: "tai nghe" }, { cat: "Đồ vật", word: "đồng hồ" },
  { cat: "Đồ vật", word: "cây dù" }, { cat: "Đồ vật", word: "kính râm" },
  { cat: "Đồ vật", word: "chìa khóa" }, { cat: "Đồ vật", word: "cây bút" },
  { cat: "Đồ vật", word: "quyển sách" }, { cat: "Đồ vật", word: "cái kéo" },
  { cat: "Đồ vật", word: "cái quạt" }, { cat: "Đồ vật", word: "bóng đèn" },
  { cat: "Đồ vật", word: "cái ghế" }, { cat: "Đồ vật", word: "cái bàn" },
  { cat: "Đồ vật", word: "cái giường" }, { cat: "Đồ vật", word: "tivi" },
  { cat: "Đồ vật", word: "máy ảnh" }, { cat: "Đồ vật", word: "đàn guitar" },
  { cat: "Đồ vật", word: "trống" }, { cat: "Đồ vật", word: "balo" },
  { cat: "Đồ vật", word: "đôi giày" }, { cat: "Đồ vật", word: "nón lá" },
  { cat: "Đồ vật", word: "chiếc nhẫn" }, { cat: "Đồ vật", word: "bình nước" },

  // Thiên nhiên (20)
  { cat: "Thiên nhiên", word: "mặt trời" }, { cat: "Thiên nhiên", word: "mặt trăng" },
  { cat: "Thiên nhiên", word: "ngôi sao" }, { cat: "Thiên nhiên", word: "cầu vồng" },
  { cat: "Thiên nhiên", word: "đám mây" }, { cat: "Thiên nhiên", word: "sấm sét" },
  { cat: "Thiên nhiên", word: "ngọn núi" }, { cat: "Thiên nhiên", word: "núi lửa" },
  { cat: "Thiên nhiên", word: "sóng biển" }, { cat: "Thiên nhiên", word: "hòn đảo" },
  { cat: "Thiên nhiên", word: "bông hoa" }, { cat: "Thiên nhiên", word: "cây thông" },
  { cat: "Thiên nhiên", word: "xương rồng" }, { cat: "Thiên nhiên", word: "bông tuyết" },
  { cat: "Thiên nhiên", word: "ngọn lửa" }, { cat: "Thiên nhiên", word: "thác nước" },
  { cat: "Thiên nhiên", word: "cây dừa" }, { cat: "Thiên nhiên", word: "chiếc lá" },
  { cat: "Thiên nhiên", word: "giọt mưa" }, { cat: "Thiên nhiên", word: "sao băng" },

  // Phương tiện (18)
  { cat: "Phương tiện", word: "xe đạp" }, { cat: "Phương tiện", word: "xe máy" },
  { cat: "Phương tiện", word: "ô tô" }, { cat: "Phương tiện", word: "xe buýt" },
  { cat: "Phương tiện", word: "tàu hỏa" }, { cat: "Phương tiện", word: "máy bay" },
  { cat: "Phương tiện", word: "trực thăng" }, { cat: "Phương tiện", word: "tên lửa" },
  { cat: "Phương tiện", word: "tàu thủy" }, { cat: "Phương tiện", word: "thuyền buồm" },
  { cat: "Phương tiện", word: "tàu ngầm" }, { cat: "Phương tiện", word: "khinh khí cầu" },
  { cat: "Phương tiện", word: "xe cứu thương" }, { cat: "Phương tiện", word: "xe cứu hỏa" },
  { cat: "Phương tiện", word: "xe tăng" }, { cat: "Phương tiện", word: "ván trượt" },
  { cat: "Phương tiện", word: "xích lô" }, { cat: "Phương tiện", word: "xe tải" },

  // Nghề nghiệp (18)
  { cat: "Nghề nghiệp", word: "bác sĩ" }, { cat: "Nghề nghiệp", word: "giáo viên" },
  { cat: "Nghề nghiệp", word: "cảnh sát" }, { cat: "Nghề nghiệp", word: "lính cứu hỏa" },
  { cat: "Nghề nghiệp", word: "đầu bếp" }, { cat: "Nghề nghiệp", word: "phi công" },
  { cat: "Nghề nghiệp", word: "phi hành gia" }, { cat: "Nghề nghiệp", word: "họa sĩ" },
  { cat: "Nghề nghiệp", word: "ca sĩ" }, { cat: "Nghề nghiệp", word: "nông dân" },
  { cat: "Nghề nghiệp", word: "cầu thủ" }, { cat: "Nghề nghiệp", word: "nha sĩ" },
  { cat: "Nghề nghiệp", word: "thợ cắt tóc" }, { cat: "Nghề nghiệp", word: "cướp biển" },
  { cat: "Nghề nghiệp", word: "ninja" }, { cat: "Nghề nghiệp", word: "phù thủy" },
  { cat: "Nghề nghiệp", word: "nhiếp ảnh gia" }, { cat: "Nghề nghiệp", word: "lập trình viên" },

  // Địa điểm (18)
  { cat: "Địa điểm", word: "ngôi nhà" }, { cat: "Địa điểm", word: "lâu đài" },
  { cat: "Địa điểm", word: "bệnh viện" }, { cat: "Địa điểm", word: "trường học" },
  { cat: "Địa điểm", word: "sân bóng" }, { cat: "Địa điểm", word: "bãi biển" },
  { cat: "Địa điểm", word: "kim tự tháp" }, { cat: "Địa điểm", word: "tháp Eiffel" },
  { cat: "Địa điểm", word: "cầu vượt" }, { cat: "Địa điểm", word: "công viên" },
  { cat: "Địa điểm", word: "rạp phim" }, { cat: "Địa điểm", word: "hải đăng" },
  { cat: "Địa điểm", word: "chợ quê" }, { cat: "Địa điểm", word: "lều trại" },
  { cat: "Địa điểm", word: "chùa" }, { cat: "Địa điểm", word: "cửa hàng" },
  { cat: "Địa điểm", word: "hồ bơi" }, { cat: "Địa điểm", word: "cối xay gió" },

  // Hành động & Khác (20)
  { cat: "Hành động", word: "bơi lội" }, { cat: "Hành động", word: "câu cá" },
  { cat: "Hành động", word: "đá bóng" }, { cat: "Hành động", word: "đạp xe" },
  { cat: "Hành động", word: "ngủ gật" }, { cat: "Hành động", word: "khóc" },
  { cat: "Hành động", word: "cười" }, { cat: "Hành động", word: "hát karaoke" },
  { cat: "Hành động", word: "chụp ảnh" }, { cat: "Hành động", word: "nấu ăn" },
  { cat: "Hành động", word: "leo núi" }, { cat: "Hành động", word: "chạy bộ" },
  { cat: "Hành động", word: "nhảy dây" }, { cat: "Hành động", word: "đọc sách" },
  { cat: "Hành động", word: "tưới cây" }, { cat: "Hành động", word: "đánh răng" },
  { cat: "Hành động", word: "trái tim" }, { cat: "Hành động", word: "người tuyết" },
  { cat: "Hành động", word: "robot" }, { cat: "Hành động", word: "vương miện" }
];

export const WORD_CHAIN_STARTERS = [
  "bánh mì", "mặt trời", "xe đạp", "hoa hồng", "cà phê", "mùa xuân",
  "điện thoại", "máy bay", "hạnh phúc", "tình bạn", "biển xanh", "con đường",
  "trà sữa", "đồng hồ", "quyển sách", "ngôi sao", "mưa rào", "gió nhẹ",
  "núi cao", "cầu vồng", "dưa hấu", "nắng vàng", "trăng tròn", "bầu trời",
  "sân bóng", "bóng đá", "nhà cửa", "bàn học", "cửa sổ", "đôi giày",
  "chìa khóa", "bút mực", "giấy trắng", "bầu bạn", "bạn thân", "gia đình",
  "yêu thương", "kỷ niệm", "ước mơ", "niềm vui", "tiếng cười", "âm nhạc",
  "bài hát", "giọng ca", "cánh diều", "dòng sông", "làng quê", "phố cổ",
  "chợ đêm", "đèn lồng", "pháo hoa", "tết đến", "mùa thu", "lá vàng",
  "cây xanh", "vườn hoa", "đồng lúa", "con cá", "chú mèo", "bạn nhỏ",
  "học sinh", "giáo viên", "trường học", "bảng đen", "viên phấn", "phòng học",
  "thư viện", "máy tính", "bàn phím", "màn hình", "tai nghe", "pin sạc",
  "túi xách", "áo khoác", "quần dài", "mũ len", "khăn quàng", "bông tai",
  "bánh kem", "bánh ngọt", "kẹo mút", "sữa chua", "nước cam", "sinh tố",
  "cơm tấm", "bún bò", "phở gà", "cháo lòng", "lẩu thái", "gà rán",
  "khoai tây", "cà chua", "hành tây", "rau xanh", "trái cây", "cam ngọt",
  "xoài chín", "chuối vàng", "nho tím", "dâu tây", "táo đỏ", "quả dừa",
  "chân trời", "cơn mưa", "ánh nắng", "sóng biển", "bờ cát", "hòn đảo",
  "công viên", "bảo tàng", "rạp phim", "sân bay", "nhà ga", "bến xe",
  "khách sạn", "cầu vượt", "hầm chui", "ngã tư", "đèn đỏ", "giao thông",
  "du lịch", "hành trình", "phiêu lưu", "khám phá", "bản đồ", "máy ảnh"
];

export const WHEEL_PRESETS = [
  {
    id: "food",
    label: "🍜 Hôm nay ăn gì?",
    options: ["Phở bò", "Bún chả", "Cơm tấm", "Bánh mì", "Mì cay", "Trà sữa + đồ vặt", "Lẩu nướng", "Sushi"]
  },
  {
    id: "weekend",
    label: "🎉 Đi đâu cuối tuần?",
    options: ["Cà phê chill", "Xem phim", "Đi ăn lẩu", "Ở nhà chơi game", "Dạo phố / hồ", "Đi bowling", "Karaoke", "Ngủ nướng"]
  },
  {
    id: "chore",
    label: "🧹 Ai làm việc nhà?",
    options: ["Người A", "Người B", "Người C", "Cả nhóm cùng làm", "Miễn 1 lượt", "Quay lại lần nữa"]
  },
  {
    id: "game",
    label: "🎮 Chơi gì bây giờ?",
    options: ["Caro", "Nối từ", "Vẽ đoán chữ", "Trivia đố vui", "Vẽ chung", "Xem chung YouTube"]
  }
];

export function stripViAccents(input) {
  return String(input || "")
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/đ/g, "d")
    .replace(/Đ/g, "D");
}

export function normalizeGuess(input) {
  return String(input || "")
    .normalize("NFC")
    .trim()
    .toLowerCase()
    .replace(/\s+/g, " ");
}

export function normalizeWordChain(input) {
  return String(input || "")
    .normalize("NFC")
    .trim()
    .toLowerCase()
    .replace(/[^\p{L}\s]/gu, " ")
    .replace(/\s+/g, " ")
    .trim();
}

// Permissive yet realistic Vietnamese syllable structure check (filters garbage like "aaa", "xyz1", "qwert")
const VI_ONSETS = "(?:ngh|ng|nh|ch|tr|th|ph|kh|gh|gi|qu|[bcdfghklmnpqrstvwxzđ])?";
const VI_RHYMES = "[aăâeêioôơuưyàáảãạằắẳẵặầấẩẫậèéẻẽẹềếểễệìíỉĩịòóỏõọồốổỗộờớởỡợùúủũụừứửữựỳýỷỹỵ]{1,3}(?:ch|nh|ng|[cmnptuioy])?";
const VI_SYLLABLE_RE = new RegExp(`^${VI_ONSETS}${VI_RHYMES}$`, "u");
const VI_VOWEL_RE = /[aăâeêioôơuưyàáảãạằắẳẵặầấẩẫậèéẻẽẹềếểễệìíỉĩịòóỏõọồốổỗộờớởỡợùúủũụừứửữựỳýỷỹỵ]/u;

export function isPlausibleViSyllable(syl) {
  if (!syl || syl.length > 7) return false;
  if (!VI_VOWEL_RE.test(syl)) return false;
  if (/(.)\1{2,}/u.test(syl)) return false;
  return VI_SYLLABLE_RE.test(syl);
}

export function validateWordChainMove(prevWord, rawNext, usedWords = []) {
  const prev = normalizeWordChain(prevWord);
  const next = normalizeWordChain(rawNext);
  if (!next) return { ok: false, reason: "Hãy nhập từ gồm 2 tiếng!" };
  const parts = next.split(" ");
  if (parts.length !== 2) return { ok: false, reason: "Mỗi lượt cần đúng 2 tiếng (ví dụ: 'mặt trời')." };
  if (!isPlausibleViSyllable(parts[0]) || !isPlausibleViSyllable(parts[1])) {
    return { ok: false, reason: "Từ chưa hợp lệ theo âm tiết tiếng Việt." };
  }
  const prevParts = prev.split(" ");
  if (prevParts.length >= 2 && parts[0] !== prevParts[prevParts.length - 1]) {
    return { ok: false, reason: `Phải bắt đầu bằng tiếng "${prevParts[prevParts.length - 1]}".` };
  }
  const usedSet = usedWords instanceof Set ? usedWords : new Set(usedWords.map((w) => normalizeWordChain(w)));
  if (usedSet.has(next)) {
    return { ok: false, reason: `Từ "${next}" đã được dùng rồi!` };
  }
  return { ok: true, word: next };
}

export function makeWordHint(word, revealedCount = 0) {
  const norm = String(word || "").normalize("NFC");
  const chars = [...norm];
  let revealBudget = revealedCount;
  return chars.map((ch, idx) => {
    if (ch === " ") return "  ";
    if (revealBudget > 0 && idx % 3 === 0) {
      revealBudget--;
      return ch.toUpperCase();
    }
    return "_";
  }).join(" ");
}
