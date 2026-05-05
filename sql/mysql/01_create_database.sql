-- Выполните в MySQL от имени пользователя с правами CREATE (обычно root).
-- Клиент: MySQL Workbench, DBeaver, командная строка: mysql -u root -p

CREATE DATABASE IF NOT EXISTS contracts_db
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

-- Права для приложения (по желанию отдельного пользователя вместо root):
-- CREATE USER 'contracts_app'@'localhost' IDENTIFIED BY 'ваш_надёжный_пароль';
-- GRANT ALL PRIVILEGES ON contracts_db.* TO 'contracts_app'@'localhost';
-- FLUSH PRIVILEGES;

-- Таблицы создаются автоматически при первом запуске сервера (Hibernate hbm2ddl.auto=update).
