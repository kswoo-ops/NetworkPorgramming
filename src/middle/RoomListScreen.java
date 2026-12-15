package middle;

import javax.swing.*;
import java.awt.*;
import java.io.*;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

public class RoomListScreen extends JFrame {
    private static final Color BOARD = new Color(35, 92, 66);
    private static final Color PAPER = new Color(246, 236, 205);
    private static final Color PAPER_LIGHT = new Color(255, 250, 233);
    private static final Color PAPER_EDGE = new Color(194, 167, 113);
    private static final Color INK = new Color(73, 58, 38);
    private static final Color CHALK = new Color(249, 246, 225);
    private static final Color SELECTED_BG = new Color(251, 224, 148);

    private final Socket socket;
    private final ObjectOutputStream out;
    private final ObjectInputStream in;
    private final String myName;

    private volatile boolean running = true;
    private List<RoomInfo> rooms = new ArrayList<>();
    private String selectedRoomId = null;

    private final JPanel roomListPanel = new JPanel();
    private final JLabel statusLabel = new JLabel("방을 만들거나 기존 방을 선택해 입장하세요.");
    private final JButton joinButton = new JButton("방 입장");
    private final JButton createButton = new JButton("방 생성");
    private final JButton refreshButton = new JButton("새로고침");

    public RoomListScreen(Socket socket, ObjectOutputStream out, ObjectInputStream in, String myName) {
        this.socket = socket;
        this.out = out;
        this.in = in;
        this.myName = myName;

        setTitle("마법소녀 - 교실 목록 (" + myName + ")");
        setSize(860, 540);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        JPanel background = new JPanel(new BorderLayout(14, 12));
        background.setBackground(BOARD);
        background.setBorder(BorderFactory.createEmptyBorder(18, 20, 20, 20));
        setContentPane(background);

        JLabel title = new JLabel("마법소녀 교실 목록", SwingConstants.CENTER);
        title.setFont(new Font("맑은 고딕", Font.BOLD, 23));
        title.setForeground(CHALK);
        background.add(title, BorderLayout.NORTH);

        background.add(buildRoomListPanel(), BorderLayout.CENTER);
        background.add(buildBottomPanel(), BorderLayout.SOUTH);

        startReceiveThread();
        send("ROOM_LIST");
    }

    private JPanel buildRoomListPanel() {
        JPanel box = new JPanel(new BorderLayout(0, 10));
        box.setBackground(PAPER);
        box.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(PAPER_EDGE, 2),
                BorderFactory.createEmptyBorder(12, 12, 12, 12)));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel listTitle = new JLabel("열린 교실");
        listTitle.setFont(new Font("맑은 고딕", Font.BOLD, 18));
        listTitle.setForeground(INK);

        styleButton(refreshButton);
        GameAudio.onClick(refreshButton, e -> send("ROOM_LIST"));

        header.add(listTitle, BorderLayout.WEST);
        styleButton(createButton);
        GameAudio.onClick(createButton, e -> showCreateRoomDialog());
        JPanel headerActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        headerActions.setOpaque(false);
        headerActions.add(createButton);
        headerActions.add(refreshButton);
        header.add(headerActions, BorderLayout.EAST);

        roomListPanel.setLayout(new BoxLayout(roomListPanel, BoxLayout.Y_AXIS));
        roomListPanel.setBackground(PAPER_LIGHT);
        roomListPanel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JScrollPane scroll = new JScrollPane(roomListPanel);
        scroll.getViewport().setBackground(PAPER_LIGHT);
        scroll.setBorder(BorderFactory.createLineBorder(PAPER_EDGE));

        box.add(header, BorderLayout.NORTH);
        box.add(scroll, BorderLayout.CENTER);
        return box;
    }

    private JPanel buildBottomPanel() {
        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.setOpaque(false);

        JPanel actionBar = new JPanel(new BorderLayout(8, 0));
        actionBar.setOpaque(false);

        statusLabel.setForeground(CHALK);
        statusLabel.setFont(new Font("맑은 고딕", Font.PLAIN, 13));

        styleButton(joinButton);
        joinButton.setPreferredSize(new Dimension(140, 40));
        GameAudio.onClick(joinButton, e -> joinSelectedRoom());

        actionBar.add(statusLabel, BorderLayout.CENTER);
        actionBar.add(joinButton, BorderLayout.EAST);

        bottom.add(actionBar, BorderLayout.SOUTH);
        return bottom;
    }

    private void showCreateRoomDialog() {
        JDialog dialog = new JDialog(this, "마법소녀 - 방 생성", true);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setResizable(false);
        JPanel board = new JPanel(new BorderLayout(0, 12));
        board.setBackground(BOARD);
        board.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        dialog.setContentPane(board);

        JLabel heading = new JLabel("새 교실 만들기", SwingConstants.CENTER);
        heading.setFont(new Font("맑은 고딕", Font.BOLD, 21));
        heading.setForeground(CHALK);
        board.add(heading, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(PAPER);
        form.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(PAPER_EDGE, 2),
                BorderFactory.createEmptyBorder(16, 16, 16, 16)));
        JTextField roomNameField = new JTextField(20);
        roomNameField.setFont(new Font("맑은 고딕", Font.PLAIN, 14));
        roomNameField.setBackground(PAPER_LIGHT);
        roomNameField.setForeground(INK);
        roomNameField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(PAPER_EDGE),
                BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        JSpinner maxPlayersSpinner = new JSpinner(new SpinnerNumberModel(6, 2, 12, 1));
        JSpinner.DefaultEditor editor = (JSpinner.DefaultEditor) maxPlayersSpinner.getEditor();
        editor.getTextField().setEditable(false);
        editor.getTextField().setBackground(PAPER_LIGHT);
        editor.getTextField().setForeground(INK);
        JLabel nameLabel = new JLabel("방 이름");
        JLabel countLabel = new JLabel("최대 인원");
        for (JLabel label : new JLabel[]{nameLabel, countLabel}) {
            label.setFont(new Font("맑은 고딕", Font.BOLD, 14));
            label.setForeground(INK);
        }
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6, 4, 6, 4);
        c.anchor = GridBagConstraints.WEST;
        c.gridx = 0; c.gridy = 0;
        form.add(nameLabel, c);
        c.gridx = 1; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
        form.add(roomNameField, c);
        c.gridx = 0; c.gridy = 1; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        form.add(countLabel, c);
        c.gridx = 1;
        form.add(maxPlayersSpinner, c);
        board.add(form, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton cancel = new JButton("취소");
        JButton confirm = new JButton("방 만들기");
        styleButton(cancel);
        styleButton(confirm);
        GameAudio.onClick(cancel, e -> dialog.dispose());
        GameAudio.onClick(confirm, e -> {
            String title = roomNameField.getText().trim().replace(":", "").replace(",", "").trim();
            if (title.isEmpty()) title = myName + "님의 교실";
            int maxPlayers = (Integer) maxPlayersSpinner.getValue();
            dialog.dispose();
            if (running) send("CREATE_ROOM:" + maxPlayers + ":" + title);
        });
        actions.add(cancel);
        actions.add(confirm);
        board.add(actions, BorderLayout.SOUTH);
        dialog.getRootPane().setDefaultButton(confirm);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    private void joinSelectedRoom() {
        if (selectedRoomId == null || selectedRoomId.isEmpty()) {
            statusLabel.setText("입장할 방을 먼저 선택하세요.");
            return;
        }
        send("JOIN_ROOM:" + selectedRoomId);
    }

    private void send(Object obj) {
        try {
            synchronized (out) {
                out.writeObject(obj);
                out.flush();
                out.reset();
            }
        } catch (IOException e) {
            SwingUtilities.invokeLater(() -> statusLabel.setText("서버로 요청을 보내지 못했습니다."));
        }
    }

    private void startReceiveThread() {
        new Thread(() -> {
            try {
                Object obj;
                while (running && (obj = in.readObject()) != null) {
                    if (!running) {
                        break;
                    }
                    handleMessage(obj);
                }
            } catch (Exception e) {
                if (!running) {
                    return;
                }
                e.printStackTrace();
                SwingUtilities.invokeLater(() -> {
                    if (!running) return;
                    JOptionPane.showMessageDialog(this, "서버와의 연결이 끊어졌습니다.");
                    dispose();
                    new ConnectScreen().setVisible(true);
                });
            }
        }, "roomlist-receive").start();
    }

    private void handleMessage(Object obj) {
        if (obj instanceof String) {
            String line = (String) obj;
            if (line.startsWith("ROOM_JOIN_OK:")) {
                String enteredRoomName = line.substring(13);
                running = false;
                SwingUtilities.invokeLater(() -> {
                    dispose();
                    new LobbyScreen(socket, out, in, myName, enteredRoomName).setVisible(true);
                });
            } else if (line.startsWith("ROOM_FAIL:")) {
                String err = line.substring(10);
                SwingUtilities.invokeLater(() -> statusLabel.setText(err));
            } else if (line.startsWith("NOTIFY:")) {
                String msg = line.substring(7);
                SwingUtilities.invokeLater(() -> statusLabel.setText(msg));
            }
        } else if (obj instanceof SketchMessage) {
            SketchMessage msg = (SketchMessage) obj;
            if ("ROOM_LIST".equals(msg.getType())) {
                List<RoomInfo> list = msg.getRoomList();
                SwingUtilities.invokeLater(() -> updateRooms(list));
            }
        }
    }

    private void updateRooms(List<RoomInfo> list) {
        this.rooms = list != null ? new ArrayList<>(list) : new ArrayList<>();
        boolean stillExists = false;
        for (RoomInfo r : this.rooms) {
            if (r.getRoomId().equals(selectedRoomId)) {
                stillExists = true;
                break;
            }
        }
        if (!stillExists) {
            selectedRoomId = !this.rooms.isEmpty() ? this.rooms.get(0).getRoomId() : null;
        }
        refreshRoomListUI();
    }

    private void refreshRoomListUI() {
        roomListPanel.removeAll();
        if (rooms.isEmpty()) {
            JLabel empty = new JLabel("현재 열린 방이 없습니다. 위의 방 생성 버튼을 눌러보세요!", SwingConstants.CENTER);
            empty.setForeground(INK);
            empty.setFont(new Font("맑은 고딕", Font.PLAIN, 14));
            empty.setAlignmentX(Component.CENTER_ALIGNMENT);
            roomListPanel.add(Box.createVerticalGlue());
            roomListPanel.add(empty);
            roomListPanel.add(Box.createVerticalGlue());
        } else {
            for (RoomInfo r : rooms) {
                roomListPanel.add(makeRoomRow(r));
                roomListPanel.add(Box.createVerticalStrut(8));
            }
        }
        roomListPanel.revalidate();
        roomListPanel.repaint();
    }

    private JPanel makeRoomRow(RoomInfo room) {
        boolean isSelected = room.getRoomId().equals(selectedRoomId);
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setBackground(isSelected ? SELECTED_BG : PAPER);
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(PAPER_EDGE, isSelected ? 2 : 1),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        String stateStr = room.isPlaying() ? "[진행중]" : "[대기중]";
        JLabel left = new JLabel(stateStr + " " + room.getRoomName() + "  (방장: " + room.getHostName() + ")");
        left.setFont(new Font("맑은 고딕", Font.BOLD, 14));
        left.setForeground(INK);

        JLabel right = new JLabel(room.getCurrentCount() + " / " + room.getMaxCount() + "명");
        right.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        right.setForeground(INK);

        row.add(left, BorderLayout.CENTER);
        row.add(right, BorderLayout.EAST);

        row.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                GameAudio.click();
                selectedRoomId = room.getRoomId();
                refreshRoomListUI();
                if (e.getClickCount() == 2) {
                    joinSelectedRoom();
                }
            }
        });
        return row;
    }

    private static void styleButton(JButton button) {
        button.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        button.setBackground(new Color(236, 205, 135));
        button.setForeground(INK);
        button.setFocusPainted(false);
        button.setOpaque(true);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(PAPER_EDGE),
                BorderFactory.createEmptyBorder(6, 12, 6, 12)));
    }
}