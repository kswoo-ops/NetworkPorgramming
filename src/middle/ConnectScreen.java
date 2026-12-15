
package middle;

import javax.swing.*;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;

public class ConnectScreen extends JFrame {

    private static final String DEFAULT_IP = "localhost";
    private static final String DEFAULT_PORT = "5000";
    private static final String LOGO_PATH = "logo.png";

    private static final Color BOARD = new Color(35, 92, 66);
    private static final Color PAPER = new Color(246, 236, 205);
    private static final Color PAPER_LIGHT = new Color(255, 250, 233);
    private static final Color PAPER_EDGE = new Color(194, 167, 113);
    private static final Color INK = new Color(73, 58, 38);
    private static final Color CHALK = new Color(249, 246, 225);
    private static final Color GOLD = new Color(236, 205, 135);

    private final JTextField nickField = new JTextField(16);
    private final JTextField ipField = new JTextField(DEFAULT_IP, 16);
    private final JTextField portField = new JTextField(DEFAULT_PORT, 16);
    private final JButton startButton = new RoundedButton();
    private final JLabel messageLabel = new JLabel(" ", SwingConstants.CENTER);

    public ConnectScreen() {
        setTitle("마법소녀 - 접속");
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        // 전체 배경
        JPanel background = new JPanel(new BorderLayout(0, 25));
        background.setBackground(BOARD);
        background.setBorder(BorderFactory.createEmptyBorder(20, 40, 20, 40));
        setContentPane(background);

        // 상단 로고
        JLabel logo = new JLabel(loadLogo(), SwingConstants.CENTER);
        logo.setPreferredSize(new Dimension(230, 90));
        background.add(logo, BorderLayout.NORTH);

        // 접속 정보 입력 영역
        JPanel inputPanel = new JPanel(new GridLayout(3, 1, 0, 8));
        inputPanel.setBackground(PAPER);
        inputPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(PAPER_EDGE, 2),
                BorderFactory.createEmptyBorder(14, 16, 14, 16)));

        inputPanel.add(makeRow("닉네임", nickField));
        inputPanel.add(makeRow("IP주소", ipField));
        inputPanel.add(makeRow("포트번호", portField));
        JPanel centerPanel = new JPanel(new GridBagLayout());
        centerPanel.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        centerPanel.add(inputPanel, gbc);
        background.add(centerPanel, BorderLayout.CENTER);

        // 하단 시작 버튼
        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.setOpaque(false);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        buttons.setOpaque(false);
        buttons.add(startButton);

        startButton.setPreferredSize(new Dimension(280, 46));
        GameAudio.onClick(startButton, e -> tryConnect());

        messageLabel.setForeground(CHALK);
        messageLabel.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        messageLabel.setPreferredSize(new Dimension(0, 20));

        bottom.add(buttons, BorderLayout.NORTH);
        bottom.add(messageLabel, BorderLayout.CENTER);
        background.add(bottom, BorderLayout.SOUTH);

        getRootPane().setDefaultButton(startButton);

        pack();
        setSize(Math.max(500, getWidth()), Math.max(540, getHeight()));
        setMinimumSize(getSize());
        setLocationRelativeTo(null);
    }

    // 로고 불러오기
    private ImageIcon loadLogo() {
        URL url = getClass().getResource("/middle/image/" + LOGO_PATH);

        if (url == null) {
            System.err.println("로고 이미지를 찾을 수 없습니다.");
            return null;
        }

        try {
            BufferedImage original = ImageIO.read(url);
            if (original == null) return null;

            double scale = Math.min(230.0 / original.getWidth(),
                    90.0 / original.getHeight());

            int w = Math.max(1, (int) Math.round(original.getWidth() * scale));
            int h = Math.max(1, (int) Math.round(original.getHeight() * scale));

            BufferedImage resized = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = resized.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(original, 0, 0, w, h, null);
            g.dispose();

            return new ImageIcon(resized);
        } catch (IOException e) {
            return null;
        }
    }

    // 텍스트 입력창
    private JPanel makeRow(String title, JTextField field) {
        JPanel row = new JPanel(new BorderLayout(0, 5));
        row.setOpaque(false);

        JLabel label = new JLabel(title);
        label.setFont(new Font("맑은 고딕", Font.BOLD, 14));
        label.setForeground(INK);

        field.setFont(new Font("맑은 고딕", Font.PLAIN, 15));
        field.setBackground(PAPER_LIGHT);
        field.setForeground(INK);
        field.setCaretColor(INK);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(PAPER_EDGE),
                BorderFactory.createEmptyBorder(3, 10, 3, 10)));

        Dimension size = field.getPreferredSize();
        field.setPreferredSize(new Dimension(size.width, Math.max(34, size.height)));

        row.add(label, BorderLayout.NORTH);
        row.add(field, BorderLayout.CENTER);
        return row;
    }

    // 둥근 시작 버튼
    private static class RoundedButton extends JButton {
        RoundedButton() {
            super("시작");
            setFont(new Font("맑은 고딕", Font.BOLD, 17));
            setForeground(INK);
            setFocusPainted(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);

            if (!isEnabled()) g2.setColor(new Color(190, 180, 150));
            else if (getModel().isPressed()) g2.setColor(new Color(210, 178, 105));
            else if (getModel().isRollover()) g2.setColor(new Color(251, 224, 148));
            else g2.setColor(GOLD);

            int w = getWidth(), h = getHeight();
            g2.fillRoundRect(1, 1, w - 2, h - 2, h, h);
            g2.setColor(PAPER_EDGE);
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawRoundRect(1, 1, w - 3, h - 3, h, h);
            g2.dispose();

            super.paintComponent(g);
        }
    }

    // 접속 정보 검사
    private void tryConnect() {
        if (!startButton.isEnabled()) return;

        String nick = nickField.getText().trim();
        String ip = ipField.getText().trim();

        if (nick.isEmpty()) {
            messageLabel.setText("닉네임을 입력하세요.");
            return;
        }

        if (nick.contains(":") || nick.contains(",")) {
            messageLabel.setText("닉네임에는 ':' 와 ',' 를 쓸 수 없습니다.");
            return;
        }

        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            messageLabel.setText("포트번호는 숫자로 입력하세요.");
            return;
        }

        if (port < 1 || port > 65535) {
            messageLabel.setText("올바른 포트번호를 입력하세요.");
            return;
        }

        startButton.setEnabled(false);
        messageLabel.setText("접속 중...");
        new Thread(() -> connect(nick, ip, port)).start();
    }

    // 서버 접속
    private void connect(String nick, String ip, int port) {
        Socket socket = new Socket();

        try {
            socket.connect(new InetSocketAddress(ip, port), 3000);

            ObjectOutputStream out = new ObjectOutputStream(socket.getOutputStream());
            out.flush();
            ObjectInputStream in = new ObjectInputStream(socket.getInputStream());

            out.writeObject("JOIN:" + nick);
            out.flush();
            out.reset();

            Object response = in.readObject();

            if ("JOIN_OK".equals(response)) {
                SwingUtilities.invokeLater(() ->
                        new RoomListScreen(socket, out, in, nick).setVisible(true));
            } else {
                socket.close();
                fail(response instanceof String && ((String) response).startsWith("JOIN_FAIL:")
                        ? ((String) response).substring(10)
                        : "알 수 없는 응답입니다.");
            }
        } catch (Exception e) {
            try { socket.close(); } catch (IOException ignored) {}
            fail("서버에 연결할 수 없습니다. IP와 포트를 확인하세요.");
        }
    }

    private void fail(String message) {
        SwingUtilities.invokeLater(() -> {
            messageLabel.setText(message);
            startButton.setEnabled(true);
        });
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ConnectScreen().setVisible(true));
    }
}
