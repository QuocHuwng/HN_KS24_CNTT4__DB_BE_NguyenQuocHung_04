-- F2. Doanh thu theo ngày chiếu (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT cast(s.start_time as date) as ngay,
       count(*) as so_luot_dat,
       sum(b.total_amount) as doanh_thu
from booking b
join showtime s on s.id = b.showtime_id
where b.status = 'CONFIRMED'
group by cast(s.start_time as date)
order by ngay asc;