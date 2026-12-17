package middle;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;

// 히스토리 화면 여러 곳에서 같이 쓰려고 분리함
final class HistoryPanel extends JPanel {
    private final JPanel entries = new JPanel();
    private final JScrollPane scroll;
    private final Color ink;

    HistoryPanel(String title, Color ink) {
        super(new BorderLayout(0, 8));
        this.ink = ink;
        setOpaque(false);
        JLabel heading = new JLabel(title, JLabel.CENTER);
        heading.setFont(new Font("맑은 고딕", Font.BOLD, 17));
        heading.setForeground(ink);
        entries.setLayout(new BoxLayout(entries, BoxLayout.Y_AXIS));
        entries.setBackground(GameTheme.PAPER);
        entries.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        scroll = new JScrollPane(entries, JScrollPane.VERTICAL_SCROLLBAR_ALWAYS,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        add(heading, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
    }

    // 홀수 페이지는 그림, 짝수는 글로 표시 (0부터 시작)
    void addEntry(int page, BufferedImage image, String text, String author, int width) {
        boolean drawing = page % 2 == 1;
        JPanel row = new JPanel(new FlowLayout(drawing ? FlowLayout.RIGHT : FlowLayout.LEFT, 0, 0));
        row.setOpaque(false);

        JPanel bubble = new JPanel(new BorderLayout(0, 5));
        bubble.setBackground(GameTheme.PAPER_LIGHT);
        bubble.setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));
        JLabel name = new JLabel(author == null ? "" : author);
        name.setForeground(ink);
        bubble.add(name, BorderLayout.NORTH);

        if (drawing && image != null) {
            int height = Math.max(1, (int) ((double) width * image.getHeight() / image.getWidth()));
            bubble.add(new JLabel(new ImageIcon(image.getScaledInstance(width, height, Image.SCALE_SMOOTH))),
                    BorderLayout.CENTER);
        } else {
            JTextArea area = new JTextArea(text == null || text.trim().isEmpty() ? "(미입력)" : text);
            area.setEditable(false);
            area.setLineWrap(true);
            area.setWrapStyleWord(true);
            area.setOpaque(false);
            area.setFont(new Font("맑은 고딕", Font.BOLD, 18));
            area.setForeground(ink);
            area.setSize(width, Short.MAX_VALUE);
            area.setPreferredSize(new Dimension(width, Math.max(32, area.getPreferredSize().height)));
            bubble.add(area, BorderLayout.CENTER);
        }

        row.add(bubble);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        entries.add(row);
        entries.add(Box.createVerticalStrut(12));
        entries.revalidate();
        entries.repaint();
    }

    void scrollToTop() {
        SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(0));
    }

    // 새 히스토리 추가하면 스크롤 맨 아래로
    void scrollToBottom() {
        SwingUtilities.invokeLater(() -> {
            scroll.validate();
            JScrollBar bar = scroll.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
        });
    }
}
