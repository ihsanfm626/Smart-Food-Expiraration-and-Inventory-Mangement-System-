CREATE DATABASE IF NOT EXISTS freshstock_pbo CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE freshstock_pbo;

CREATE TABLE admins (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(50) NOT NULL UNIQUE,
  password_hash VARCHAR(255) NOT NULL
) ENGINE=InnoDB;

CREATE TABLE categories (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(100) NOT NULL UNIQUE
) ENGINE=InnoDB;

CREATE TABLE products (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  sku VARCHAR(50) NOT NULL UNIQUE,
  name VARCHAR(150) NOT NULL,
  category_id BIGINT NOT NULL,
  type ENUM('FRESH','PACKAGED') NOT NULL,
  selling_price DECIMAL(15,0) NOT NULL,
  min_stock INT NOT NULL,
  target_stock INT NOT NULL,
  required_storage ENUM('ROOM','CHILLER','FREEZER') NOT NULL,
  active BOOLEAN NOT NULL DEFAULT TRUE,
  FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE RESTRICT,
  CHECK (selling_price > 0),
  CHECK (min_stock >= 0 AND target_stock > min_stock)
) ENGINE=InnoDB;

CREATE TABLE inventory_batches (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  product_id BIGINT NOT NULL,
  batch_code VARCHAR(50) NOT NULL,
  expiry_date DATE NOT NULL,
  actual_storage ENUM('ROOM','CHILLER','FREEZER') NOT NULL,
  quantity INT NOT NULL,
  unit_cost DECIMAL(15,0) NOT NULL,
  UNIQUE (product_id, batch_code),
  INDEX idx_fefo (product_id, expiry_date, id),
  FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE RESTRICT,
  CHECK (quantity >= 0),
  CHECK (unit_cost > 0)
) ENGINE=InnoDB;

CREATE TABLE stock_transactions (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  product_id BIGINT NOT NULL,
  admin_id BIGINT NOT NULL,
  type ENUM('IN','SALE','DISPOSAL') NOT NULL,
  created_at DATETIME NOT NULL,
  FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE RESTRICT,
  FOREIGN KEY (admin_id) REFERENCES admins(id) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE transaction_details (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  transaction_id BIGINT NOT NULL,
  batch_id BIGINT NOT NULL,
  quantity INT NOT NULL,
  unit_cost DECIMAL(15,0) NOT NULL,
  unit_sale_price DECIMAL(15,0) NOT NULL DEFAULT 0,
  discount_percent INT NOT NULL DEFAULT 0,
  FOREIGN KEY (transaction_id) REFERENCES stock_transactions(id) ON DELETE RESTRICT,
  FOREIGN KEY (batch_id) REFERENCES inventory_batches(id) ON DELETE RESTRICT,
  CHECK (quantity > 0),
  CHECK (unit_cost > 0 AND unit_sale_price >= 0),
  CHECK (discount_percent BETWEEN 0 AND 100)
) ENGINE=InnoDB;
