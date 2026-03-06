        java.awt.EventQueue.invokeLater(new Runnable() {
            public void run() {
                Session sess = Session.getInstance();
                login login = new login();
                if (sess.isInstanceEmpty()) {
    JOptionPane.showMessageDialog(null, "Unauthorized. Please log in.");
    new login().setVisible(true);
} else {
    // open the normal screen
}
            }
        });
    }

    private void setupTransactionTable() {
        DefaultTableModel model = new DefaultTableModel(
                new Object[][]{},
                new String[]{
                    "p_id", "p_name", "description", "price", "stock"
                }
        ) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        jTable1.setModel(model);
    }

    private void setupOrderTable() {
        DefaultTableModel model = new DefaultTableModel(
                new Object[][]{},
                new String[]{
                    "Order ID", "Product", "Quantity", "Total", "Date"
                }
        ) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        jTable2.setModel(model);
    }

    private void ensureTransactionsTableExists() {
        String sql = "CREATE TABLE IF NOT EXISTS transactions ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "user_id INTEGER NOT NULL, "
                + "product_id INTEGER NOT NULL, "
                + "quantity INTEGER NOT NULL, "
                + "total NUMERIC NOT NULL, "
                + "date TEXT NOT NULL DEFAULT (CURRENT_TIMESTAMP), "
                + "brand TEXT NOT NULL"
                + ")";

        try (Connection conn = config.connectDB();
             Statement st = conn != null ? conn.createStatement() : null) {
            if (conn == null) {
                JOptionPane.showMessageDialog(this, "Database connection failed. Make sure hservice.db is available.");
                return;
            }
            st.executeUpdate(sql);
        } catch (SQLException e) {
            JOptionPane.showMessageDialog(this, "Failed to create transactions table: " + e.getMessage());
        }
    }

    private void ensureProductsTableExists() {
        String sql = "CREATE TABLE IF NOT EXISTS products ("
                + "p_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "p_name TEXT NOT NULL, "
                + "description TEXT NOT NULL, "
                + "price NUMERIC NOT NULL, "
                + "stock INTEGER NOT NULL"
                + ")";

        try (Connection conn = config.connectDB();
             Statement st = conn != null ? conn.createStatement() : null) {
            if (conn == null) {
                JOptionPane.showMessageDialog(this, "Database connection failed. Make sure hservice.db is available.");
                return;
            }
            st.executeUpdate(sql);
        } catch (SQLException e) {
            JOptionPane.showMessageDialog(this, "Failed to create products table: " + e.getMessage());
        }
    }

    private void createTransactionFromSelectedProduct() {
        int selectedRow = jTable1.getSelectedRow();
        if (selectedRow < 0) {
            JOptionPane.showMessageDialog(this, "Please select a product from the table first.");
            return;
        }

        DefaultTableModel model = (DefaultTableModel) jTable1.getModel();

        Object idObj = model.getValueAt(selectedRow, 0);
        Object nameObj = model.getValueAt(selectedRow, 1);
        Object priceObj = model.getValueAt(selectedRow, 3);

        if (idObj == null || nameObj == null || priceObj == null) {
            JOptionPane.showMessageDialog(this, "Selected product is invalid.");
            return;
        }

        int productId;
        try {
            productId = Integer.parseInt(idObj.toString());
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Invalid product ID.");
            return;
        }

        String productName = nameObj.toString();

        BigDecimal price;
        try {
            if (priceObj instanceof BigDecimal) {
                price = (BigDecimal) priceObj;
            } else if (priceObj instanceof Number) {
                price = BigDecimal.valueOf(((Number) priceObj).doubleValue());
            } else {
                price = new BigDecimal(priceObj.toString());
            }
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Invalid product price.");
            return;
        }

        String qtyStr = JOptionPane.showInputDialog(
                this,
                "Enter quantity:",
                "1"
        );

        if (qtyStr == null) {
            return; // cancelled
        }

        int quantity;
        try {
            quantity = Integer.parseInt(qtyStr.trim());
            if (quantity <= 0) {
                JOptionPane.showMessageDialog(this, "Quantity must be greater than 0.");
                return;
            }
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Invalid quantity.");
            return;
        }
        Session sess = Session.getInstance();
        BigDecimal total = price.multiply(BigDecimal.valueOf(quantity));
        int currentUserId = sess.getUserId(); // 0 if not set

        String insertSql = "INSERT INTO transactions (user_id, product_id, quantity, total, date, brand) "
                + "VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, ?)";

        try (Connection conn = config.connectDB();
             PreparedStatement ps = conn != null ? conn.prepareStatement(insertSql) : null) {
            if (conn == null) {
                JOptionPane.showMessageDialog(this, "Database connection failed. Cannot create transaction.");
                return;
            }

            ps.setInt(1, currentUserId);
            ps.setInt(2, productId);
            ps.setInt(3, quantity);
            ps.setBigDecimal(4, total);
            ps.setString(5, productName); // store product name in brand column

            ps.executeUpdate();
            JOptionPane.showMessageDialog(this, "Transaction created successfully.");
            loadOrderItemsFromDatabase();
            // Show receipt and automatically open print dialog
            showAndPrintReceipt(productName, quantity, price, total);
        } catch (SQLException e) {
            JOptionPane.showMessageDialog(this, "Failed to create transaction: " + e.getMessage());
        }
    }

    /** Build receipt text for display and printing. */
    private String buildReceiptText(String productName, int quantity, BigDecimal unitPrice, BigDecimal total) {
        String dateStr = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
        StringBuilder sb = new StringBuilder();
        sb.append("================================\n");
        sb.append("         PHONESHOP\n");
        sb.append("       Sales Receipt\n");
        sb.append("================================\n\n");
        sb.append("Date: ").append(dateStr).append("\n\n");
        sb.append("--------------------------------\n");
        sb.append("Item          Qty   Price   Total\n");
        sb.append("--------------------------------\n");
        sb.append(String.format("%-14s %3d   %6.2f   %7.2f\n", productName, quantity, unitPrice.doubleValue(), total.doubleValue()));
        sb.append("--------------------------------\n");
        sb.append(String.format("TOTAL AMOUNT:        Php %,.2f\n", total.doubleValue()));
        sb.append("================================\n");
        sb.append("   Thank you for your purchase!\n");
        sb.append("================================\n");
        return sb.toString();
    }

    /** Show receipt in a dialog and automatically open the print dialog. */
    private void showAndPrintReceipt(String productName, int quantity, BigDecimal unitPrice, BigDecimal total) {
        String receiptText = buildReceiptText(productName, quantity, unitPrice, total);

        JTextArea area = new JTextArea(receiptText, 22, 34);
        area.setFont(new java.awt.Font("Monospaced", java.awt.Font.PLAIN, 12));
        area.setEditable(false);
        JScrollPane scroll = new JScrollPane(area);
        JDialog dialog = new JDialog(this, "Receipt", false);
        dialog.getContentPane().add(scroll);
        dialog.pack();
        dialog.setLocationRelativeTo(this);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.setVisible(true);

        // Automatically print receipt to default printer
        try {
            PrinterJob job = PrinterJob.getPrinterJob();
            job.setPrintable(new ReceiptPrintable(receiptText));
            job.print();
        } catch (PrinterException e) {
            JOptionPane.showMessageDialog(this, "Could not print receipt: " + e.getMessage());
        }
    }

    /** Printable implementation for receipt. */
    private static

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.print.PageFormat;
import java.awt.print.Printable;
import static java.awt.print.Printable.NO_SUCH_PAGE;
import static java.awt.print.Printable.PAGE_EXISTS;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.text.SimpleDateFormat;
import java.util.Date;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.table.DefaultTableModel;

 class ReceiptPrintable implements Printable {
        private final String receiptText;

        ReceiptPrintable(String receiptText) {
            this.receiptText = receiptText;
        }

        @Override
        public int print(Graphics g, PageFormat pf, int pageIndex) throws PrinterException {
            if (pageIndex > 0) {
                return NO_SUCH_PAGE;
            }
            Graphics2D g2 = (Graphics2D) g;
            g2.translate(pf.getImageableX(), pf.getImageableY());
            int y = 20;
            int lineHeight = g2.getFontMetrics().getHeight();
            for (String line : receiptText.split("\n")) {
                g2.drawString(line, 20, y);
                y += lineHeight;
            }
            return PAGE_EXISTS;
        }
    }

    private void loadTransactionsFromDatabase() {
        String sql = "SELECT p_id, p_name, description, price, stock FROM products";

        try (Connection conn = config.connectDB();
             PreparedStatement ps = conn != null ? conn.prepareStatement(sql) : null) {
            if (conn == null) {
                JOptionPane.showMessageDialog(this, "Database connection failed. Make sure hservice.db is available.");
                return;
            }

            try (ResultSet rs = ps.executeQuery()) {
                DefaultTableModel model = (DefaultTableModel) jTable1.getModel();
                model.setRowCount(0);

                while (rs.next()) {
                    Object[] row = new Object[]{
                        rs.getInt("p_id"),
                        rs.getString("p_name"),
                        rs.getString("description"),
                        rs.getBigDecimal("price"),
                        rs.getInt("stock")
                    };
                    model.addRow(row);
                }
            }
        } catch (SQLException e) {
            JOptionPane.showMessageDialog(this, "Failed to load products: " + e.getMessage());
        }
    }

    private void loadOrderItemsFromDatabase() {
        Session sess = Session.getInstance();
        int currentUserId = sess.getUserId();
        String baseSql = "SELECT id, brand, quantity, total, date FROM transactions";
        boolean filterByUser = currentUserId > 0;
        String sql = filterByUser ? (baseSql + " WHERE user_id = ?") : baseSql;

        try (Connection conn = config.connectDB();
             PreparedStatement ps = conn != null ? conn.prepareStatement(sql) : null) {
            if (conn == null) {
                JOptionPane.showMessageDialog(this, "Database connection failed. Make sure hservice.db is available.");
                return;
            }
            if (filterByUser) {
                ps.setInt(1, currentUserId);
            }

            try (ResultSet rs = ps.executeQuery()) {
                DefaultTableModel model = (DefaultTableModel) jTable2.getModel();
                model.setRowCount(0);

                while (rs.next()) {
                    Object[] row = new Object[]{
                        rs.getInt("id"),
                        rs.getString("brand"),
                        rs.getInt("quantity"),
                        rs.getBigDecimal("total"),
                        rs.getString("date")
                    };
                    model.addRow(row);
                }
            }
        } catch (SQLException e) {
            JOptionPane.showMessageDialog(this, "Failed to load order items: " + e.getMessage());
        }
    }