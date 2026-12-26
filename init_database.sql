-- 儿童智慧医护管理系统（课程演示版）数据库初始化脚本
-- 以 MySQL root 身份执行一次；正式使用前请修改演示口令。
CREATE DATABASE IF NOT EXISTS childcare_demo
  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
CREATE USER IF NOT EXISTS 'childcare'@'localhost' IDENTIFIED BY 'Childcare@2026';
CREATE USER IF NOT EXISTS 'childcare'@'127.0.0.1' IDENTIFIED BY 'Childcare@2026';
GRANT ALL PRIVILEGES ON childcare_demo.* TO 'childcare'@'localhost';
GRANT ALL PRIVILEGES ON childcare_demo.* TO 'childcare'@'127.0.0.1';
FLUSH PRIVILEGES;
