package middle;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public class ClientEx extends JFrame {
    private static final String BACKGROUND_PATH = "mainGameBackground.png";
    private static final Color INK = new Color(76, 53, 83);
    private static final Color PAPER = new Color(250, 241, 215, 205);
    private static final Color EDGE = new Color(173, 142, 125, 180);
    private static final int CANVAS_WIDTH = 850;
    private static final int CANVAS_HEIGHT = 480;

    private final BufferedImage themeBackground = loadBackground();
    private final BufferedImage grain = createGrain();

    private Socket socket;                  // 대기실에서 전달받을 소켓
    private ObjectOutputStream out;         // 대기실에서 전달받을 출력 스트림
    private ObjectInputStream in;           // 대기실에서 전달받을 입력 스트림
    private String myNick;                  // 내 닉네임
    private volatile boolean listening = true;
    private volatile boolean returningToLobby = false;

    private List<BufferedImage> sketchBook = new ArrayList<>();
    private List<String> pageTypes = new ArrayList<>();
    private List<String> textPagesContent = new ArrayList<>();

    private int myCurrentWriteIndex = 0;
    private int viewingPageIndex = 0;

    private JPanel centerCardPanel;
    private CardLayout cardLayout;

    private JPanel controlPanel;
    private CardLayout controlCardLayout;

    private BufferedImage canvasImage;
    private Graphics2D g2d;
    private int prevX = -1, prevY = -1;

    private JLabel infoLabel;
    private JLabel wordLabel;

    private JButton passButton;

    // 결과 조회 및 투표 모드 상태
    private boolean isResultMode = false;
    private List<SketchResultBook> resultBooks = new ArrayList<>();
    private List<List<BufferedImage>> decodedResultImages = new ArrayList<>();
    private int selectedBookIndex = 0;
    private int selectedResultPageIndex = 0;

    private int votedBookIndex = -1;
    private boolean hasSubmittedVote = false;
    private boolean isVoteFinished = false;
    private int voteSubmittedCount = 0;
    private int voteTotalCount = 0;
    private List<Integer> winnerBookIndices = new ArrayList<>();
    private int[] finalVoteCounts = new int[0];

    private JPanel resultBookButtonsPanel;
    private JButton prevPageButton;
    private JButton nextPageButton;
    private JLabel resultPageCounterLabel;
    private JButton voteSelectButton;
    private JButton voteCompleteButton;
    private JLabel voteStatusLabel;

    private boolean isGameStarted = false;
    private boolean isWaitingForSwap = false;
    private String myOriginalOwnerId = "TEMP_ID";
    private Color currentDrawColor = Color.BLACK;
    private Color penColor = Color.BLACK;
    private int brushSize = 3;
    private boolean erasing = false;
    private String mySecretWord = "";

    // UI 테스트용 생성자
    private String roomName = "교실";
    
    public ClientEx() {
        this.myNick = "테스트";
        this.mySecretWord = "사과";
        this.isGameStarted = true;

        initUI();

        wordLabel.setText("내 제시어: [" + mySecretWord + "]");
        updateUIState();
    }

    public ClientEx(Socket socket, ObjectOutputStream out,
                    ObjectInputStream in, String myNick) {
        this(socket, out, in, myNick, "교실");
    }

    public ClientEx(Socket socket, ObjectOutputStream out,
                    ObjectInputStream in, String myNick, String roomName) {
        this.socket = socket;
        this.out = out;
        this.in = in;
        this.myNick = myNick;
        this.roomName = roomName != null ? roomName : "교실";

        initUI();
        startListeningServer();
        updateUIState();
    }

    // UI 단독 실행용 main 메서드
    public static void main(String[] args) {
        SwingUtilities.invokeLater(ClientEx::new);
    }

    // 기존 생성자 (서버 연동용)
    
    private void initUI() {
        setTitle("텔레스트레이션 릴레이 스케치북 [" + (myNick != null ? myNick : "플레이어") + "]");
        setSize(1050, 700);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1000, 650));

        BoardPanel board = new BoardPanel();
        setContentPane(board);

        cardLayout = new CardLayout();
        centerCardPanel = new JPanel(cardLayout);
        centerCardPanel.setOpaque(false);
        board.add(centerCardPanel, "canvas");
        addNewPageLocally("DRAW", null, "");

        JPanel topPanel = new PaperPanel(new BorderLayout());
        wordLabel = new JLabel("내 제시어: [게임 준비 후 공개됩니다]", JLabel.CENTER);
        wordLabel.setFont(new Font("SansSerif", Font.BOLD, 16));
        wordLabel.setForeground(INK);
        topPanel.add(wordLabel);
        board.add(topPanel, "topic");

        // 왼쪽: 색상 팔레트 배치
        JPanel palette = new PaperPanel(new BorderLayout(0, 5));
        JLabel paletteTitle = new JLabel("색상", JLabel.CENTER);
        paletteTitle.setForeground(INK);
        palette.add(paletteTitle, BorderLayout.NORTH);

        JPanel colors = new JPanel(new GridLayout(5, 3, 4, 4));
        colors.setOpaque(false);
        Color[] swatches = {
                Color.BLACK, Color.GRAY, Color.WHITE,
                new Color(222, 49, 59), new Color(255, 155, 39), new Color(250, 214, 51),
                new Color(48, 155, 83), new Color(90, 205, 130), new Color(52, 176, 209),
                new Color(51, 86, 193), new Color(132, 74, 180), new Color(234, 107, 164),
                new Color(130, 81, 48), new Color(222, 171, 115), new Color(255, 209, 219)
        };

        JPanel preview = new JPanel();
        preview.setBackground(Color.BLACK);
        preview.setPreferredSize(new Dimension(20, 24));
        preview.setBorder(BorderFactory.createLineBorder(EDGE));

        for (Color color : swatches) {
            JButton button = new JButton();
            button.setBackground(color);
            button.setOpaque(true);
            button.setContentAreaFilled(true);
            button.setBorder(BorderFactory.createLineBorder(EDGE));
            button.setFocusPainted(false);
            button.setToolTipText(String.format("#%06X", color.getRGB() & 0xffffff));
            button.addActionListener(e -> {
                penColor = color;
                erasing = false;
                currentDrawColor = color;
                preview.setBackground(color);
                updateBrush();
            });
            colors.add(button);
        }

        palette.add(colors, BorderLayout.CENTER);
        palette.add(preview, BorderLayout.SOUTH);
        board.add(palette, "palette");

        infoLabel = new JLabel("", JLabel.CENTER);
        infoLabel.setForeground(new Color(255, 246, 219));
        infoLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
        updateInfoLabel();
        board.add(infoLabel, "info");

        // 오른쪽 위: 펜/지우개. 오른쪽 아래는 칠판 장식 전용으로 비워 둠.
        JPanel rightTools = new PaperPanel(new GridLayout(2, 1, 0, 5));
        JButton pen = new JButton("펜");
        JButton eraser = new JButton("지우개");
        styleButton(pen);
        styleButton(eraser);
        pen.addActionListener(e -> {
            erasing = false;
            currentDrawColor = penColor;
            updateBrush();
        });
        eraser.addActionListener(e -> {
            erasing = true;
            currentDrawColor = Color.WHITE;
            updateBrush();
        });
        rightTools.add(pen);
        rightTools.add(eraser);
        board.add(rightTools, "tools");

        controlCardLayout = new CardLayout();
        controlPanel = new PaperPanel(controlCardLayout);

        JPanel drawControls = new JPanel(new GridBagLayout());
        drawControls.setOpaque(false);
        JLabel sizeLabel = new JLabel("굵기");
        sizeLabel.setForeground(INK);
        JSlider brush = new JSlider(1, 24, brushSize);
        brush.setOpaque(false);
        brush.setPreferredSize(new Dimension(150, 24));
        brush.addChangeListener(e -> {
            brushSize = brush.getValue();
            updateBrush();
        });

        passButton = new JButton("제출");
        passButton.setEnabled(false);
        styleButton(passButton);

        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.insets = new Insets(0, 6, 0, 6);
        c.gridx = 0;
        drawControls.add(sizeLabel, c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        drawControls.add(brush, c);
        c.gridx = 2;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        drawControls.add(passButton, c);

        // 결과 열람 + 투표 컨트롤 (2단 구성: 상단 스케치북 선택 버튼, 하단 페이지 이동 & 투표)
        JPanel resultControls = new JPanel(new BorderLayout(0, 4));
        resultControls.setOpaque(false);

        resultBookButtonsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        resultBookButtonsPanel.setOpaque(false);
        JScrollPane bookButtonsScroll = new JScrollPane(resultBookButtonsPanel);
        bookButtonsScroll.setOpaque(false);
        bookButtonsScroll.getViewport().setOpaque(false);
        bookButtonsScroll.setBorder(null);
        bookButtonsScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        bookButtonsScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);

        JPanel bottomActionBar = new JPanel(new BorderLayout(8, 0));
        bottomActionBar.setOpaque(false);

        JPanel navPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        navPanel.setOpaque(false);
        prevPageButton = new JButton("◀ 이전");
        nextPageButton = new JButton("다음 ▶");
        resultPageCounterLabel = new JLabel("1 / 1");
        resultPageCounterLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
        resultPageCounterLabel.setForeground(INK);
        styleButton(prevPageButton);
        styleButton(nextPageButton);
        prevPageButton.setEnabled(false);
        nextPageButton.setEnabled(false);

        prevPageButton.addActionListener(e -> {
            if (isResultMode && selectedResultPageIndex > 0) {
                showResultPage(selectedBookIndex, selectedResultPageIndex - 1);
            }
        });
        nextPageButton.addActionListener(e -> {
            if (isResultMode) {
                showResultPage(selectedBookIndex, selectedResultPageIndex + 1);
            }
        });

        navPanel.add(prevPageButton);
        navPanel.add(resultPageCounterLabel);
        navPanel.add(nextPageButton);

        JPanel votePanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        votePanel.setOpaque(false);

        voteStatusLabel = new JLabel("투표 대기 (0/0)");
        voteStatusLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        voteStatusLabel.setForeground(INK);

        voteSelectButton = new JButton("👍 이 히스토리에 투표");
        voteCompleteButton = new JButton("✅ 투표 완료");
        styleButton(voteSelectButton);
        styleButton(voteCompleteButton);
        voteCompleteButton.setEnabled(false);

        voteSelectButton.addActionListener(e -> selectCurrentBookVote());
        voteCompleteButton.addActionListener(e -> submitMyVote());

        votePanel.add(voteStatusLabel);
        votePanel.add(voteSelectButton);
        votePanel.add(voteCompleteButton);

        bottomActionBar.add(navPanel, BorderLayout.WEST);
        bottomActionBar.add(votePanel, BorderLayout.EAST);

        resultControls.add(bookButtonsScroll, BorderLayout.NORTH);
        resultControls.add(bottomActionBar, BorderLayout.SOUTH);

        controlPanel.add(drawControls, "DRAW_CONTROLS");
        controlPanel.add(resultControls, "RESULT_CONTROLS");
        controlCardLayout.show(controlPanel, "DRAW_CONTROLS");
        board.add(controlPanel, "controls");

        passButton.addActionListener(e -> {
            if (!isGameStarted || isWaitingForSwap || isResultMode) {
                return;
            }
            if (out != null) {
                try {
                    syncCurrentPageComponent();

                    List<byte[]> allPagesBytes = new ArrayList<>();
                    int limit = Math.min(myCurrentWriteIndex, sketchBook.size() - 1);
                    for (int i = 0; i <= limit; i++) {
                        BufferedImage pageImg = sketchBook.get(i);
                        ByteArrayOutputStream baos = new ByteArrayOutputStream();
                        ImageIO.write(pageImg, "png", baos);
                        allPagesBytes.add(baos.toByteArray());
                    }

                    SketchMessage msg = new SketchMessage("PASS_PAGE", allPagesBytes, myCurrentWriteIndex,
                            myOriginalOwnerId);
                    msg.setTextContents(new ArrayList<>(textPagesContent));

                    synchronized (out) {
                        out.writeObject(msg);
                        out.flush();
                        out.reset();
                    }

                    isWaitingForSwap = true;
                    updateUIState();
                    JOptionPane.showMessageDialog(this, "페이지를 제출했습니다! 다른 참가자들의 작성을 기다립니다.");
                } catch (IOException ex) {
                    ex.printStackTrace();
                    JOptionPane.showMessageDialog(this, "페이지 전송 중 오류가 발생했습니다: " + ex.getMessage());
                }
            }
        });

        setVisible(true);
    }

    public void handleGameStart(SketchMessage msg) {
        if (msg == null) {
            return;
        }
        this.isGameStarted = true;
        this.isResultMode = false;
        this.votedBookIndex = -1;
        this.hasSubmittedVote = false;
        this.isVoteFinished = false;
        this.winnerBookIndices.clear();
        this.finalVoteCounts = new int[0];

        if (controlCardLayout != null && controlPanel != null) {
            controlCardLayout.show(controlPanel, "DRAW_CONTROLS");
        }
        if (msg.getSecretWord() != null) {
            this.mySecretWord = msg.getSecretWord();
        }
        if (msg.getOwnerId() != null) {
            this.myOriginalOwnerId = msg.getOwnerId();
        }

        SwingUtilities.invokeLater(() -> {
            wordLabel.setText("🎯 내 제시어: [" + mySecretWord + "] (비밀!)");
            wordLabel.setForeground(new Color(0, 128, 0));
            updateUIState();
            JOptionPane.showMessageDialog(this, "🎮 게임 시작! 첫 번째 페이지(0번)에 제시어 [" + mySecretWord + "]를 그림으로 그려보세요!");
        });
    }

    private void startListeningServer() {
        new Thread(() -> {
            try {
                Object obj;
                while (listening && !returningToLobby && (obj = in.readObject()) != null) {
                    if (!listening || returningToLobby) {
                        break;
                    }
                    if (obj instanceof String) {
                        String line = (String) obj;
                        if (line.startsWith("NOTIFY:")) {
                            String msgStr = line.substring(7);
                            SwingUtilities.invokeLater(() -> {
                                if (!returningToLobby) {
                                    JOptionPane.showMessageDialog(this, msgStr);
                                }
                            });
                        } else if (line.startsWith("VOTE_STATUS:")) {
                            String[] parts = line.substring(12).split(",");
                            if (parts.length == 2) {
                                try {
                                    int done = Integer.parseInt(parts[0].trim());
                                    int total = Integer.parseInt(parts[1].trim());
                                    SwingUtilities.invokeLater(() -> {
                                        if (!returningToLobby) {
                                            voteSubmittedCount = done;
                                            voteTotalCount = total;
                                            updateVoteControls();
                                        }
                                    });
                                } catch (NumberFormatException ignored) {
                                }
                            }
                        }
                    } else if (obj instanceof SketchMessage) {
                        SketchMessage msg = (SketchMessage) obj;

                        if ("GAME_START".equals(msg.getType())) {
                            handleGameStart(msg);
                        } else if ("RECEIVE_BOOK".equals(msg.getType())) {
                            List<byte[]> receivedPagesBytes = msg.getAllPagesData();
                            List<String> receivedTexts = msg.getTextContents();
                            if (msg.getOwnerId() != null) {
                                myOriginalOwnerId = msg.getOwnerId();
                            }
                            boolean isCompleted = msg.isCompleted();

                            SwingUtilities.invokeLater(() -> {
                                if (returningToLobby) return;
                                disposeCurrentGraphics();
                                sketchBook.clear();
                                pageTypes.clear();
                                textPagesContent.clear();
                                centerCardPanel.removeAll();

                                try {
                                    if (receivedPagesBytes != null) {
                                        for (int i = 0; i < receivedPagesBytes.size(); i++) {
                                            byte[] bArr = receivedPagesBytes.get(i);
                                            BufferedImage img = (bArr != null && bArr.length > 0)
                                                    ? ImageIO.read(new ByteArrayInputStream(bArr))
                                                    : null;

                                            String pType = (i % 2 == 0) ? "DRAW" : "TEXT";
                                            String tContent = (receivedTexts != null && i < receivedTexts.size()
                                                    && receivedTexts.get(i) != null)
                                                            ? receivedTexts.get(i)
                                                            : "";

                                            addNewPageLocally(pType, img, tContent);
                                        }
                                    }

                                    if (!isCompleted) {
                                        String nextType = (sketchBook.size() % 2 == 0) ? "DRAW" : "TEXT";
                                        addNewPageLocally(nextType, null, "");
                                    }
                                } catch (IOException e) {
                                    e.printStackTrace();
                                }

                                isWaitingForSwap = false;
                                if (isCompleted) {
                                    isGameStarted = false;
                                }
                                updateUIState();
                                switchPageToView(myCurrentWriteIndex);

                                if (isCompleted) {
                                    JOptionPane.showMessageDialog(this,
                                            "🎉 내 스케치북이 돌아왔습니다! 가장 웃긴 히스토리에 투표해 주세요.",
                                            "게임 종료", JOptionPane.INFORMATION_MESSAGE);
                                } else {
                                    JOptionPane.showMessageDialog(this, "✨ 새로운 스케치북을 전달받았습니다!");
                                }
                            });
                        } else if ("GAME_RESULTS".equals(msg.getType())) {
                            List<SketchResultBook> books = msg.getResultBooks();
                            SwingUtilities.invokeLater(() -> {
                                if (!returningToLobby) {
                                    enterResultViewerMode(books);
                                }
                            });
                        } else if ("VOTE_RESULT".equals(msg.getType())) {
                            List<Integer> winners = msg.getWinnerIndices();
                            int[] counts = msg.getVoteCounts();
                            listening = false;
                            returningToLobby = true;
                            SwingUtilities.invokeLater(() -> handleVoteResult(winners, counts));
                        }
                    }
                }
            } catch (EOFException e) {
                System.out.println("서버와의 연결이 종료되었습니다 (EOF).");
            } catch (Exception e) {
                if (listening && !returningToLobby) {
                    System.out.println("서버와의 연결이 끊어졌습니다. 디버깅");
                    e.printStackTrace();
                }
            }
        }, "client-receive").start();
    }

    private void enterResultViewerMode(List<SketchResultBook> books) {
        disposeCurrentGraphics();
        isGameStarted = false;
        isWaitingForSwap = false;
        isResultMode = true;

        votedBookIndex = -1;
        hasSubmittedVote = false;
        isVoteFinished = false;
        voteSubmittedCount = 0;
        voteTotalCount = books != null ? books.size() : 0;
        winnerBookIndices = new ArrayList<>();
        finalVoteCounts = new int[books != null ? books.size() : 0];

        resultBooks = books != null ? new ArrayList<>(books) : new ArrayList<>();
        decodedResultImages = new ArrayList<>();

        for (SketchResultBook book : resultBooks) {
            List<BufferedImage> imgs = new ArrayList<>();
            List<byte[]> rawPages = book.getPagesData();
            if (rawPages != null) {
                for (byte[] bArr : rawPages) {
                    BufferedImage decoded = null;
                    if (bArr != null && bArr.length > 0) {
                        try {
                            decoded = ImageIO.read(new ByteArrayInputStream(bArr));
                        } catch (IOException ignored) {
                        }
                    }
                    imgs.add(decoded);
                }
            }
            decodedResultImages.add(imgs);
        }

        selectedBookIndex = 0;
        selectedResultPageIndex = 0;

        if (controlCardLayout != null && controlPanel != null) {
            controlCardLayout.show(controlPanel, "RESULT_CONTROLS");
        }

        setTitle("텔레스트레이션 [게임 종료 - 결과 열람 및 투표]");
        wordLabel.setForeground(INK);

        buildResultBookButtons();
        showResultPage(selectedBookIndex, selectedResultPageIndex);
        updateVoteControls();
        updateUIState();
    }

    private void selectCurrentBookVote() {
        if (!isResultMode || hasSubmittedVote || isVoteFinished) {
            return;
        }
        if (selectedBookIndex < 0 || selectedBookIndex >= resultBooks.size()) {
            return;
        }
        votedBookIndex = selectedBookIndex;
        buildResultBookButtons();
        updateVoteControls();
    }

    private void submitMyVote() {
        if (!isResultMode || hasSubmittedVote || isVoteFinished) {
            return;
        }
        if (votedBookIndex < 0 || votedBookIndex >= resultBooks.size()) {
            JOptionPane.showMessageDialog(this, "먼저 가장 웃긴 히스토리를 1개 선택해 주세요!");
            return;
        }
        if (out == null) {
            return;
        }

        try {
            synchronized (out) {
                out.writeObject("VOTE_SUBMIT:" + votedBookIndex);
                out.flush();
                out.reset();
            }
            hasSubmittedVote = true;
            buildResultBookButtons();
            updateVoteControls();
            JOptionPane.showMessageDialog(this, "투표 완료! 다른 참가자들이 투표를 마칠 때까지 기다립니다.");
        } catch (IOException ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this, "투표 전송 중 오류가 발생했습니다: " + ex.getMessage());
        }
    }

    private void handleVoteResult(List<Integer> winners, int[] counts) {
        isVoteFinished = true;
        winnerBookIndices = winners != null ? new ArrayList<>(winners) : new ArrayList<>();
        finalVoteCounts = counts != null ? counts : new int[resultBooks.size()];

        if (!winnerBookIndices.isEmpty()) {
            int firstWinner = winnerBookIndices.get(0);
            if (firstWinner >= 0 && firstWinner < resultBooks.size()) {
                selectedBookIndex = firstWinner;
                selectedResultPageIndex = 0;
            }
        }

        buildResultBookButtons();
        showResultPage(selectedBookIndex, selectedResultPageIndex);
        updateVoteControls();
        updateUIState();

        StringBuilder summary = new StringBuilder();
        for (int idx : winnerBookIndices) {
            if (idx >= 0 && idx < resultBooks.size()) {
                SketchResultBook b = resultBooks.get(idx);
                int vCount = (idx < finalVoteCounts.length) ? finalVoteCounts[idx] : 0;
                if (summary.length() > 0) {
                    summary.append(", ");
                }
                summary.append("[").append(b.getSecretWord()).append("] (시작: ")
                        .append(b.getOwnerName()).append(", ").append(vCount).append("표)");
            }
        }

        String announcement = summary.length() > 0
                ? "🏆 투표 종료! 1등 히스토리: " + summary + "\n\n확인을 누르면 대기실로 돌아갑니다."
                : "🏆 투표가 종료되었습니다!\n\n확인을 누르면 대기실로 돌아갑니다.";

        JOptionPane.showMessageDialog(this, announcement, "최종 1등 발표", JOptionPane.INFORMATION_MESSAGE);
        returnToLobby();
    }

    private void returnToLobby() {
        disposeCurrentGraphics();
        dispose();

        if (socket != null && out != null && in != null) {
            LobbyScreen lobby = new LobbyScreen(socket, out, in, myNick, roomName);
            lobby.setVisible(true);
        }
    }

    private void updateVoteControls() {
        if (!isResultMode) {
            return;
        }

        if (isVoteFinished) {
            voteStatusLabel.setText("🏆 투표 종료!");
            voteSelectButton.setText("투표 마감");
            voteSelectButton.setEnabled(false);
            voteCompleteButton.setText("집계 완료");
            voteCompleteButton.setEnabled(false);
            return;
        }

        voteStatusLabel.setText("투표 완료 " + voteSubmittedCount + "/" + voteTotalCount);

        if (hasSubmittedVote) {
            String votedWord = (votedBookIndex >= 0 && votedBookIndex < resultBooks.size())
                    ? resultBooks.get(votedBookIndex).getSecretWord()
                    : "";
            voteSelectButton.setText("선택됨: [" + votedWord + "]");
            voteSelectButton.setEnabled(false);
            voteCompleteButton.setText("투표 완료됨");
            voteCompleteButton.setEnabled(false);
        } else {
            boolean isCurrentVoted = (votedBookIndex == selectedBookIndex && votedBookIndex >= 0);
            voteSelectButton.setText(isCurrentVoted ? "✔ 이 히스토리 선택됨" : "👍 이 히스토리에 투표");
            voteSelectButton.setEnabled(true);
            voteCompleteButton.setText("✅ 투표 완료");
            voteCompleteButton.setEnabled(votedBookIndex >= 0);
        }
    }

    private void buildResultBookButtons() {
        if (resultBookButtonsPanel == null) {
            return;
        }
        resultBookButtonsPanel.removeAll();

        for (int i = 0; i < resultBooks.size(); i++) {
            final int bookIdx = i;
            SketchResultBook book = resultBooks.get(i);
            String baseLabel = (book.getSecretWord() != null && !book.getSecretWord().isEmpty())
                    ? book.getSecretWord()
                    : ("스케치북 " + (i + 1));

            StringBuilder labelBuilder = new StringBuilder();
            if (isVoteFinished && winnerBookIndices.contains(i)) {
                labelBuilder.append("👑 ");
            }
            labelBuilder.append(baseLabel);

            if (isVoteFinished && i < finalVoteCounts.length) {
                labelBuilder.append(" (").append(finalVoteCounts[i]).append("표)");
            } else if (i == votedBookIndex) {
                labelBuilder.append(" [내 투표]");
            }

            JButton btn = new JButton(labelBuilder.toString());
            styleButton(btn);
            if (isVoteFinished && winnerBookIndices.contains(i)) {
                btn.setBackground(new Color(255, 215, 115));
            } else if (i == selectedBookIndex) {
                btn.setBackground(new Color(251, 224, 148));
            } else if (i == votedBookIndex) {
                btn.setBackground(new Color(210, 232, 199));
            }

            btn.addActionListener(e -> {
                selectedBookIndex = bookIdx;
                selectedResultPageIndex = 0;
                buildResultBookButtons();
                showResultPage(selectedBookIndex, selectedResultPageIndex);
                updateVoteControls();
            });
            resultBookButtonsPanel.add(btn);
        }

        resultBookButtonsPanel.revalidate();
        resultBookButtonsPanel.repaint();
    }

    private void showResultPage(int bookIdx, int pageIdx) {
        if (resultBooks.isEmpty() || bookIdx < 0 || bookIdx >= resultBooks.size()) {
            return;
        }

        SketchResultBook book = resultBooks.get(bookIdx);
        List<BufferedImage> imgs = decodedResultImages.get(bookIdx);
        List<String> texts = book.getTextContents();

        int pageCount = Math.max(imgs != null ? imgs.size() : 0, texts != null ? texts.size() : 0);
        if (pageCount <= 0) {
            pageCount = 1;
        }

        final int safePageIdx = Math.max(0, Math.min(pageCount - 1, pageIdx));
        selectedResultPageIndex = safePageIdx;

        final BufferedImage pageImg = (imgs != null && safePageIdx < imgs.size()) ? imgs.get(safePageIdx) : null;
        final String pageText = (texts != null && safePageIdx < texts.size() && texts.get(safePageIdx) != null)
                ? texts.get(safePageIdx)
                : "";

        String answerWord = (book.getSecretWord() != null && !book.getSecretWord().isEmpty())
                ? book.getSecretWord()
                : "미상";
        String ownerLabel = (book.getOwnerName() != null && !book.getOwnerName().isEmpty())
                ? book.getOwnerName()
                : "참가자";

        if (isVoteFinished && !winnerBookIndices.isEmpty()) {
            StringBuilder winnerNames = new StringBuilder();
            for (int wIdx : winnerBookIndices) {
                if (wIdx >= 0 && wIdx < resultBooks.size()) {
                    SketchResultBook wb = resultBooks.get(wIdx);
                    int vCnt = (wIdx < finalVoteCounts.length) ? finalVoteCounts[wIdx] : 0;
                    if (winnerNames.length() > 0) {
                        winnerNames.append(" / ");
                    }
                    winnerNames.append("[").append(wb.getSecretWord()).append("](").append(vCnt).append("표)");
                }
            }
            wordLabel.setText("🏆 1등: " + winnerNames + "  |  현재 열람: [" + answerWord + "]");
            wordLabel.setForeground(new Color(153, 85, 0));
        } else {
            wordLabel.setText("정답 제시어: [" + answerWord + "]  |  시작: " + ownerLabel);
            wordLabel.setForeground(INK);
        }

        JPanel slideViewPanel = new PaperPanel(new BorderLayout(0, 8));
        JLabel slideInfoLabel = new JLabel(
                "제시어 [" + answerWord + "]  ·  페이지 " + (safePageIdx + 1) + " / " + pageCount,
                JLabel.CENTER);
        slideInfoLabel.setFont(new Font("SansSerif", Font.BOLD, 16));
        slideInfoLabel.setForeground(new Color(0, 102, 204));

        JPanel drawArea = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (pageImg != null) {
                    double scale = Math.min((double) getWidth() / Math.max(1, pageImg.getWidth()),
                            (double) getHeight() / Math.max(1, pageImg.getHeight()));
                    int w = (int) (pageImg.getWidth() * scale);
                    int h = (int) (pageImg.getHeight() * scale);
                    g.drawImage(pageImg, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h, this);
                } else if (!pageText.isEmpty()) {
                    g.setColor(INK);
                    g.setFont(new Font("SansSerif", Font.BOLD, 24));
                    FontMetrics fm = g.getFontMetrics();
                    int y = 80;
                    for (String line : pageText.split("\n", -1)) {
                        g.drawString(line, 50, y);
                        y += fm.getHeight();
                    }
                }
            }
        };
        drawArea.setOpaque(false);

        slideViewPanel.add(slideInfoLabel, BorderLayout.NORTH);
        slideViewPanel.add(drawArea, BorderLayout.CENTER);

        centerCardPanel.add(slideViewPanel, "RESULT_VIEW");
        cardLayout.show(centerCardPanel, "RESULT_VIEW");

        if (prevPageButton != null) {
            prevPageButton.setEnabled(safePageIdx > 0);
        }
        if (nextPageButton != null) {
            nextPageButton.setEnabled(safePageIdx < pageCount - 1);
        }
        if (resultPageCounterLabel != null) {
            resultPageCounterLabel.setText((safePageIdx + 1) + " / " + pageCount);
        }
        if (infoLabel != null) {
            infoLabel.setText("<html><center>결과 열람<br>[" + answerWord + "]<br>"
                    + (safePageIdx + 1) + " / " + pageCount + "</center></html>");
        }

        centerCardPanel.revalidate();
        centerCardPanel.repaint();
    }

    private void disposeCurrentGraphics() {
        if (g2d != null) {
            g2d.dispose();
            g2d = null;
        }
    }

    private void syncCurrentPageComponent() {
        if (myCurrentWriteIndex < 0 || myCurrentWriteIndex >= pageTypes.size()
                || myCurrentWriteIndex >= sketchBook.size()) {
            return;
        }
        if ("DRAW".equals(pageTypes.get(myCurrentWriteIndex))) {
            return;
        }

        try {
            if (myCurrentWriteIndex >= centerCardPanel.getComponentCount()) {
                return;
            }
            JPanel pagePanel = (JPanel) centerCardPanel.getComponent(myCurrentWriteIndex);
            JTextArea targetTextArea = findTextAreaInComponent(pagePanel);

            if (targetTextArea != null) {
                String text = targetTextArea.getText();

                while (textPagesContent.size() <= myCurrentWriteIndex) {
                    textPagesContent.add("");
                }
                textPagesContent.set(myCurrentWriteIndex, text);

                BufferedImage img = sketchBook.get(myCurrentWriteIndex);
                Graphics2D g = img.createGraphics();
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, img.getWidth(), img.getHeight());
                g.setColor(Color.BLACK);
                g.setFont(new Font("SansSerif", Font.BOLD, 24));

                FontMetrics fm = g.getFontMetrics();
                int y = 80;
                for (String line : text.split("\n", -1)) {
                    g.drawString(line, 50, y);
                    y += fm.getHeight();
                }
                g.dispose();
            } else {
                System.out.println("디버깅 - JTextArea를 찾지 못했습니다!");
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private JTextArea findTextAreaInComponent(Component comp) {
        if (comp instanceof JTextArea) {
            return (JTextArea) comp;
        }
        if (comp instanceof Container) {
            for (Component child : ((Container) comp).getComponents()) {
                JTextArea found = findTextAreaInComponent(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private void addNewPageLocally(String type, BufferedImage loadedImage, String initialText) {
        BufferedImage newPage;
        if (loadedImage != null) {
            newPage = loadedImage;
        } else {
            newPage = new BufferedImage(CANVAS_WIDTH, CANVAS_HEIGHT, BufferedImage.TYPE_INT_RGB);
            Graphics2D gTemp = newPage.createGraphics();
            gTemp.setColor(Color.WHITE);
            gTemp.fillRect(0, 0, CANVAS_WIDTH, CANVAS_HEIGHT);
            gTemp.dispose();
        }

        sketchBook.add(newPage);
        pageTypes.add(type);
        textPagesContent.add(initialText != null ? initialText : "");

        JPanel pagePanel = createPagePanel(type, newPage, sketchBook.size() - 1, initialText);
        centerCardPanel.add(pagePanel, "PAGE_" + (sketchBook.size() - 1));

        myCurrentWriteIndex = sketchBook.size() - 1;
        switchPageToView(myCurrentWriteIndex);
    }

    private JPanel createPagePanel(String type, BufferedImage img, int index, String initialText) {
        JPanel panel = new PaperPanel(new BorderLayout(0, 8));
        if ("DRAW".equals(type)) {
            DrawingPanel drawP = new DrawingPanel(index);
            panel.add(drawP, BorderLayout.CENTER);
            JLabel hint = new JLabel("🎨 [그림 그리기] 앞사람이 적은 글자를 보고 그림으로 표현하세요!", JLabel.CENTER);
            hint.setFont(new Font("SansSerif", Font.BOLD, 14));
            hint.setForeground(INK);
            panel.add(hint, BorderLayout.NORTH);
        } else {
            JPanel textHolder = new JPanel(new GridBagLayout());
            textHolder.setOpaque(false);
            JTextArea textArea = new JTextArea(4, 25);
            textArea.setFont(new Font("SansSerif", Font.BOLD, 22));
            textArea.setLineWrap(true);

            if (index < textPagesContent.size() && textPagesContent.get(index) != null
                    && !textPagesContent.get(index).isEmpty()) {
                textArea.setText(textPagesContent.get(index));
                textArea.setEditable(false);
            } else {
                textArea.setText(initialText != null ? initialText : "");
            }

            JLabel hint = new JLabel("✍️ [글자 적기] 앞사람이 그린 그림을 보고 무엇인지 글자로 적어주세요!", JLabel.CENTER);
            hint.setFont(new Font("SansSerif", Font.BOLD, 14));
            hint.setForeground(INK);

            textArea.setOpaque(false);
            textArea.setForeground(INK);
            textArea.setCaretColor(INK);
            textArea.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
            JScrollPane scroll = new JScrollPane(textArea);
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            scroll.setBorder(BorderFactory.createLineBorder(EDGE));
            PaperPanel writingPaper = new PaperPanel(new BorderLayout());
            writingPaper.add(scroll);
            textHolder.add(writingPaper);
            panel.add(hint, BorderLayout.NORTH);
            panel.add(textHolder, BorderLayout.CENTER);
        }
        return panel;
    }

    private void switchPageToView(int targetIndex) {
        if (isResultMode) {
            return;
        }
        if (sketchBook.isEmpty()) {
            return;
        }
        if (targetIndex < 0 || targetIndex >= sketchBook.size()) {
            targetIndex = sketchBook.size() - 1;
        }

        viewingPageIndex = targetIndex;
        String currentType = pageTypes.get(viewingPageIndex);

        disposeCurrentGraphics();
        if ("DRAW".equals(currentType)) {
            canvasImage = sketchBook.get(viewingPageIndex);
            g2d = canvasImage.createGraphics();
            updateBrush();
        }

        cardLayout.show(centerCardPanel, "PAGE_" + viewingPageIndex);
        updateInfoLabel();
        repaint();
    }

    private void updateInfoLabel() {
        if (infoLabel != null && !isResultMode) {
            boolean isMyTurnPage = (viewingPageIndex == myCurrentWriteIndex);
            String statusStr = isMyTurnPage ? "✍️ 내 작성 칸" : "👀 앞사람 기록 보기 중";
            infoLabel.setText("<html><center>페이지 " + (viewingPageIndex + 1) + " / " + sketchBook.size() + "<br>"
                    + statusStr + "</center></html>");
        }
    }

    private void updateUIState() {
        if (isResultMode) {
            passButton.setEnabled(false);
            if (isVoteFinished) {
                setTitle("텔레스트레이션 [" + myNick + " - 투표 종료 / 1등 공개]");
            } else {
                setTitle("텔레스트레이션 [" + myNick + " - 결과 열람 / 투표 중]");
            }
        } else if (!isGameStarted) {
            passButton.setEnabled(false);
            setTitle("텔레스트레이션 [" + (myNick != null ? myNick : "") + " - 게임 대기 중]");
        } else {
            passButton.setEnabled(!isWaitingForSwap);
            if (isWaitingForSwap) {
                setTitle("텔레스트레이션 [" + myNick + " - 제출 완료, 다음 스케치북 대기 중... ⏳]");
            } else {
                setTitle("텔레스트레이션 [" + myNick + " - 작성 중 🎨✍️]");
            }
        }
    }

    private void updateBrush() {
        if (g2d != null) {
            g2d.setColor(currentDrawColor);
            g2d.setStroke(new BasicStroke(erasing ? Math.max(12, brushSize * 2) : brushSize,
                    BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        }
    }

    // Layout and artwork share the same coordinate system: no background cropping.
    private class BoardPanel extends JPanel {
        private final Map<String, Component> regions = new HashMap<>();

        BoardPanel() {
            super(null);
            setBackground(new Color(15, 73, 48));
        }

        @Override
        protected void addImpl(Component c, Object constraint, int index) {
            super.addImpl(c, constraint, index);
            if (constraint instanceof String) {
                regions.put((String) constraint, c);
            }
        }

        private Rectangle artwork() {
            double aspect = themeBackground == null ? 1.55
                    : (double) themeBackground.getWidth() / themeBackground.getHeight();
            int w = getWidth();
            int h = Math.min(getHeight(), (int) Math.round(w / aspect));
            w = Math.min(w, (int) Math.round(h * aspect));
            return new Rectangle((getWidth() - w) / 2, (getHeight() - h) / 2, w, h);
        }

        private void place(String key, Rectangle r, double x, double y, double w, double h) {
            Component c = regions.get(key);
            if (c != null) {
                c.setBounds(r.x + (int) (r.width * x), r.y + (int) (r.height * y),
                        (int) (r.width * w), (int) (r.height * h));
            }
        }

        @Override
        public void doLayout() {
            Rectangle r = artwork();
            place("info", r, .025, .15, .145, .09);
            place("palette", r, .035, .28, .135, .43);
            place("topic", r, .19, .15, .59, .075);
            place("canvas", r, .19, .235, .59, .51);
            place("controls", r, .19, .755, .59, .15);
            place("tools", r, .81, .24, .16, .19);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Rectangle r = artwork();
            Graphics2D gg = (Graphics2D) g.create();
            gg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            if (themeBackground != null) {
                gg.drawImage(themeBackground, r.x, r.y, r.width, r.height, this);
            }
            gg.dispose();
        }
    }

    // Theme assets: project working directory, src/middle, or classpath.
    private BufferedImage loadBackground() {
        String[] fileCandidates = {
                BACKGROUND_PATH,
                "src/middle/" + BACKGROUND_PATH,
                "middle/" + BACKGROUND_PATH,
                "image/" + BACKGROUND_PATH,
                "src/image/" + BACKGROUND_PATH,
                "src/middle/image/" + BACKGROUND_PATH,
                "../image/" + BACKGROUND_PATH,
                "../src/middle/" + BACKGROUND_PATH,
                "../../image/" + BACKGROUND_PATH,
                "../../src/middle/image/" + BACKGROUND_PATH
        };
        for (String path : fileCandidates) {
            try {
                File f = new File(path);
                if (f.isFile()) {
                    BufferedImage img = ImageIO.read(f);
                    if (img != null) {
                        return img;
                    }
                }
            } catch (IOException ignored) {
            }
        }
        String[] resourceCandidates = {
                "/" + BACKGROUND_PATH,
                "/middle/" + BACKGROUND_PATH,
                "/image/" + BACKGROUND_PATH,
                "/middle/image/" + BACKGROUND_PATH
        };
        for (String path : resourceCandidates) {
            try (InputStream stream = getClass().getResourceAsStream(path)) {
                if (stream != null) {
                    BufferedImage img = ImageIO.read(stream);
                    if (img != null) {
                        return img;
                    }
                }
            } catch (IOException ignored) {
            }
        }
        return null;
    }

    private BufferedImage createGrain() {
        BufferedImage tile = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        Random random = new Random(42);
        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 128; x++) {
                int v = random.nextBoolean() ? 75 : 255;
                tile.setRGB(x, y, new Color(v, v, v, random.nextInt(19)).getRGB());
            }
        }
        return tile;
    }

    private class PaperPanel extends JPanel {
        PaperPanel(LayoutManager layout) {
            super(layout);
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D gg = (Graphics2D) g.create();
            gg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            java.awt.geom.RoundRectangle2D shape = new java.awt.geom.RoundRectangle2D.Float(1, 1,
                    Math.max(0, getWidth() - 3), Math.max(0, getHeight() - 3), 18, 18);
            gg.setColor(PAPER);
            gg.fill(shape);
            gg.setPaint(new TexturePaint(grain, new Rectangle(0, 0, 128, 128)));
            gg.fill(shape);
            gg.setColor(EDGE);
            gg.draw(shape);
            gg.dispose();
        }
    }

    private void styleButton(JButton button) {
        button.setFont(new Font("SansSerif", Font.BOLD, 13));
        button.setForeground(INK);
        button.setBackground(new Color(250, 227, 230));
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(EDGE),
                BorderFactory.createEmptyBorder(7, 11, 7, 11)));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private class DrawingPanel extends JPanel {
        private int pageIdx;

        public DrawingPanel(int pageIdx) {
            this.pageIdx = pageIdx;
            setOpaque(false);

            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (!isGameStarted || isWaitingForSwap || isResultMode || viewingPageIndex != myCurrentWriteIndex) {
                        return;
                    }
                    prevX = imageX(e.getX());
                    prevY = imageY(e.getY());
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    prevX = -1;
                    prevY = -1;
                }
            });

            addMouseMotionListener(new MouseMotionAdapter() {
                @Override
                public void mouseDragged(MouseEvent e) {
                    if (!isGameStarted || isWaitingForSwap || isResultMode || viewingPageIndex != myCurrentWriteIndex) {
                        return;
                    }
                    int x = imageX(e.getX());
                    int y = imageY(e.getY());
                    if (prevX != -1 && prevY != -1 && g2d != null && viewingPageIndex == pageIdx) {
                        g2d.setColor(currentDrawColor);
                        g2d.drawLine(prevX, prevY, x, y);
                        repaint();
                    }
                    prevX = x;
                    prevY = y;
                }
            });
        }

        private int imageX(int x) {
            BufferedImage image = sketchBook.get(pageIdx);
            return Math.max(0, Math.min(image.getWidth() - 1, x * image.getWidth() / Math.max(1, getWidth())));
        }

        private int imageY(int y) {
            BufferedImage image = sketchBook.get(pageIdx);
            return Math.max(0, Math.min(image.getHeight() - 1, y * image.getHeight() / Math.max(1, getHeight())));
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (pageIdx < sketchBook.size() && sketchBook.get(pageIdx) != null) {
                g.drawImage(sketchBook.get(pageIdx), 0, 0, getWidth(), getHeight(), this);
            }
        }
    }
}