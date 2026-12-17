package middle;

import javax.swing.*;
import java.awt.*;

// UI 색상이나 버튼 설정 같이 쓰려고 빼둠
final class GameTheme {
    static final Color BOARD = new Color(35, 92, 66);
    static final Color BOARD_DARK = new Color(24, 70, 51);
    static final Color PAPER = new Color(246, 236, 205);
    static final Color PAPER_LIGHT = new Color(255, 250, 233);
    static final Color PAPER_EDGE = new Color(194, 167, 113);
    static final Color INK = new Color(73, 58, 38);
    static final Color CHALK = new Color(249, 246, 225);
    static final Color GOLD = new Color(236, 205, 135);
    static final Color READY_COLOR = new Color(210, 232, 199);
    static final Color SELECTED_BG = new Color(251, 224, 148);

    private GameTheme() {}

    // 버튼마다 공통으로 들어가는 스타일
    static void styleButton(JButton button, Font font, Color ink, Color background,
                            Color edge, int vertical, int horizontal, boolean handCursor) {
        button.setFont(font);
        button.setForeground(ink);
        button.setBackground(background);
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(edge),
                BorderFactory.createEmptyBorder(vertical, horizontal, vertical, horizontal)));
        if (handCursor) button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    // 방 목록이랑 대기실용 버튼
    static void styleLobbyButton(JButton button, int fontSize, int padding, boolean handCursor) {
        styleButton(button, new Font("맑은 고딕", Font.BOLD, fontSize),
                INK, GOLD, PAPER_EDGE, padding, 12, handCursor);
        button.setOpaque(true);
    }
}
