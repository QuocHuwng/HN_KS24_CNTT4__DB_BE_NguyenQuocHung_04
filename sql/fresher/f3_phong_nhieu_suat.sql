-- F3. Phòng có nhiều suất chiếu (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT r.name as room_name,
       count(s.id) as so_suat,
       sum(s.avaible_seats) as tong_ghe_trong
from room r
join showtime s on s.room_id = r.id
group by r.name
having count(s.id) >= 3
order by so_suat desc, room_name asc;