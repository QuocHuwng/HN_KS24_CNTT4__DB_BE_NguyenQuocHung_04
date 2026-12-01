-- I1. Phim dành cho khán giả từ 16 tuổi (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT title, age_rating, duration_min
from  movie
where age_rating in ('T16', 'T18')
order by age_rating desc, title asc;