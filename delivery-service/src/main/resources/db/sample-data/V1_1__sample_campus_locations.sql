-- Sample campus delivery locations for development and demos (h2 profile, or add
-- classpath:db/sample-data to spring.flyway.locations). Replace with the real campus list through the admin API.
INSERT INTO campus_locations (name, type) VALUES ('Faculty of Engineering - Main Building', 'FACULTY_BUILDING');
INSERT INTO campus_locations (name, type) VALUES ('Lecture Hall A', 'LECTURE_HALL');
INSERT INTO campus_locations (name, type) VALUES ('Central Library', 'LIBRARY');
INSERT INTO campus_locations (name, type) VALUES ('Student Dormitory 1', 'DORMITORY');
