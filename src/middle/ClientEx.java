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
import java.util.LinkedHashSet;
import java.util.Set;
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
    private String roomName = "교실";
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
    private JPanel palettePanel, toolsPanel, brushPanel;
    private JTextField guessField = new JTextField();
    private boolean autoSubmitting;
    private long deadline;
    private int totalRounds;
    private final Timer roundTimer = new Timer(100, e -> tick());
    private JPanel clockPanel;
    private JLabel roundStatus = new JLabel("", JLabel.CENTER);



    // 결과 조회 및 투표 모드 상태
    private boolean isResultMode = false;
    private JPanel historyEntries;
    private JScrollPane historyScroll;
    private JLabel historyTitle;
    private int historyBook = -1;
    private JPanel historyFooter;
    private List<SketchResultBook> resultBooks = new ArrayList<>();
    private List<List<BufferedImage>> decodedResultImages = new ArrayList<>();
    private int selectedBookIndex = 0;
    private int selectedResultPageIndex = 0;

    private Set<Integer> votedBooks = new LinkedHashSet<>();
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
    public ClientEx() {
        this.myNick = "테스트";
        this.mySecretWord = "사과";
        this.isGameStarted = true;

        initUI();

        startRound(0);
        updateUIState();
    }

    // UI 단독 실행용 main 메서드
    public static void main(String[] args) {
        SwingUtilities.invokeLater(ClientEx::new);
    }

    // 기존 생성자 (서버 연동용)
    public ClientEx(Socket socket, ObjectOutputStream out,
                    ObjectInputStream in, String myNick) {
        this(socket,out,in,myNick,"교실");
    }

    public ClientEx(Socket socket, ObjectOutputStream out, ObjectInputStream in, String myNick, String roomName) {
        this.roomName = roomName;
        this.socket = socket;
        this.out = out;
        this.in = in;
        this.myNick = myNick;

        initUI();
        startListeningServer();
        updateUIState();
    }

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
        addNewPageLocally("TEXT", null, "");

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
                GameAudio.submit();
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
        palettePanel = palette;

        infoLabel = new JLabel("", JLabel.CENTER);
        infoLabel.setForeground(new Color(255, 246, 219));
        infoLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
        updateInfoLabel();
        board.add(infoLabel, "info");

        JButton bgmButton = new JButton(new SpeakerIcon(GameAudio.isBgmMuted()));
        bgmButton.setBorder(BorderFactory.createEmptyBorder());
        bgmButton.setOpaque(false);
        bgmButton.setContentAreaFilled(false);
        bgmButton.setFocusPainted(false);
        bgmButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        bgmButton.setHorizontalAlignment(SwingConstants.CENTER);
        bgmButton.setToolTipText(GameAudio.isBgmMuted() ? "배경음악 켜기" : "배경음악 끄기");
        bgmButton.getAccessibleContext().setAccessibleName(bgmButton.getToolTipText());
        bgmButton.addActionListener(e -> {
            GameAudio.submit();
            GameAudio.setBgmMuted(!GameAudio.isBgmMuted());
            bgmButton.setIcon(new SpeakerIcon(GameAudio.isBgmMuted()));
            bgmButton.setToolTipText(GameAudio.isBgmMuted() ? "배경음악 켜기" : "배경음악 끄기");
            bgmButton.getAccessibleContext().setAccessibleName(bgmButton.getToolTipText());
        });
        board.add(bgmButton, "bgm");

        // 오른쪽 위: 펜/지우개. 오른쪽 아래는 칠판 장식 전용으로 비워 둠.
        JPanel rightTools = new PaperPanel(new GridLayout(2, 1, 0, 5));
        JButton pen = new PaperButton("펜");
        JButton eraser = new PaperButton("지우개");
        styleButton(pen);
        styleButton(eraser);
        pen.addActionListener(e -> {
            GameAudio.submit();
            erasing = false;
            currentDrawColor = penColor;
            updateBrush();
        });
        eraser.addActionListener(e -> {
            GameAudio.submit();
            erasing = true;
            currentDrawColor = Color.WHITE;
            updateBrush();
        });
        rightTools.add(pen);
        rightTools.add(eraser);
        board.add(rightTools, "tools");
        toolsPanel = rightTools;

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

        passButton = new PaperButton("제출");
        passButton.setEnabled(false);
        styleButton(passButton);

        brushPanel = new JPanel(new BorderLayout(6, 0));
        brushPanel.setOpaque(false);
        brushPanel.add(sizeLabel, BorderLayout.WEST);
        brushPanel.add(brush, BorderLayout.CENTER);
        guessField.setFont(new Font("SansSerif", Font.BOLD, 16));
        guessField.setToolTipText("제시어 또는 추측 입력");
        guessField.addActionListener(e -> { if (passButton.isEnabled()) passButton.doClick(); });
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0; c.gridx = 0; c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 6, 0, 6);
        drawControls.add(brushPanel, c);
        c.gridy = 1;
        drawControls.add(guessField, c);
        c.gridy = 0; c.gridx = 1; c.gridheight = 2; c.weightx = 0;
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

        GameAudio.onClick(prevPageButton, e -> {
            if (isResultMode && selectedResultPageIndex > 0) {
                showResultPage(selectedBookIndex, selectedResultPageIndex - 1);
            }
        });
        GameAudio.onClick(nextPageButton, e -> {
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

        GameAudio.onClick(voteSelectButton, e -> selectCurrentBookVote());
        GameAudio.onClick(voteCompleteButton, e -> submitMyVote());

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
        clockPanel = new JPanel() {
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D gg = (Graphics2D) g.create();
                gg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int d = Math.max(0, Math.min(getWidth(), getHeight()) - 6);
                int x = (getWidth()-d)/2, y = (getHeight()-d)/2;
                double left = Math.max(0, Math.min(1, (deadline-System.currentTimeMillis())/120000.0));
                gg.setColor(new Color(236,205,135)); gg.fillOval(x,y,d,d);
                gg.setColor(Color.WHITE); gg.fillArc(x,y,d,d,90,(int)Math.round(360*left));
                gg.dispose();
            }
        };
        clockPanel.setOpaque(false);
        board.add(clockPanel,"clock");
        roundStatus.setForeground(Color.WHITE);
        board.add(roundStatus,"status");
        board.add(controlPanel, "controls");



        passButton.addActionListener(e -> {
            if (!isGameStarted || isWaitingForSwap || isResultMode) {
                return;
            }
            if (!autoSubmitting) GameAudio.submit();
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
                    roundTimer.stop();
                    roundStatus.setText("다른 참가자 대기 중");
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
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> handleGameStart(msg));
            return;
        }
        this.isGameStarted = true;
        this.isResultMode = false;
        this.votedBooks = new LinkedHashSet<>();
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

        totalRounds = msg.getTotalRounds();
        GameAudio.changeStage();
        GameAudio.startBgm();
        startRound(msg.getDeadline());
    }

    private void startRound(long serverDeadline) {
        deadline = serverDeadline > 0 ? serverDeadline : System.currentTimeMillis()+120000;
        guessField.setText("");
        boolean draw = myCurrentWriteIndex % 2 == 1;
        palettePanel.setVisible(draw); toolsPanel.setVisible(draw);
        brushPanel.setVisible(draw); guessField.setVisible(!draw);
        wordLabel.setText(draw ? "내 제시어: ["+textPagesContent.get(myCurrentWriteIndex-1)+"]" :
                myCurrentWriteIndex == 0 ? "제시어를 입력하세요!" : "주제를 맞춰보세요!!!");
        roundStatus.setText("");
        clockPanel.setVisible(true);
        if (!draw) guessField.requestFocusInWindow();
        updateInfoLabel(); updateUIState(); roundTimer.restart(); clockPanel.repaint();
    }
    private void tick() {
        clockPanel.repaint();
        long seconds = Math.max(0, (deadline-System.currentTimeMillis()+999)/1000);
        roundStatus.setText(String.format("라운드 %d / %d  |  %02d:%02d", myCurrentWriteIndex+1, Math.max(1,totalRounds), seconds/60, seconds%60));
        if (System.currentTimeMillis() >= deadline) {
            roundTimer.stop();
            if (passButton.isEnabled()) {
                autoSubmitting = true;
                try { passButton.doClick(0); }
                finally { autoSubmitting = false; }
            }
        }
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
                                    roundStatus.setText(msgStr);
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

                                            String pType = (i % 2 == 0) ? "TEXT" : "DRAW";
                                            String tContent = (receivedTexts != null && i < receivedTexts.size()
                                                    && receivedTexts.get(i) != null)
                                                            ? receivedTexts.get(i)
                                                            : "";

                                            addNewPageLocally(pType, img, tContent);
                                        }
                                    }

                                    if (!isCompleted) {
                                        String nextType = (sketchBook.size() % 2 == 0) ? "TEXT" : "DRAW";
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
                                    roundTimer.stop();
                                    palettePanel.setVisible(false); toolsPanel.setVisible(false);
                                    brushPanel.setVisible(false); guessField.setVisible(false);
                                    clockPanel.setVisible(false);
                                    wordLabel.setText("결과 감상 중");
                                    roundStatus.setText("재생 대기 중");
                                } else {
                                    GameAudio.changeStage();
                                    startRound(msg.getDeadline());
                                }
                            });
                        } else if ("HISTORY_READY".equals(msg.getType())) {
                            SwingUtilities.invokeLater(() -> showHistoryReady(msg.isCompleted()));
                        } else if ("SHOW_SLIDE".equals(msg.getType())) {
                            byte[] bytes = msg.getSinglePageData();
                            BufferedImage img = bytes == null || bytes.length == 0 ? null : ImageIO.read(new ByteArrayInputStream(bytes));
                            SwingUtilities.invokeLater(() -> appendHistory(img, msg));
                        } else if ("HISTORY_BOOK_END".equals(msg.getType())) {
                            SwingUtilities.invokeLater(() -> showNextHistoryButton(msg));
                        } else if ("GAME_ABORT".equals(msg.getType())) {
                            listening = false; returningToLobby = true;
                            SwingUtilities.invokeLater(() -> { roundTimer.stop(); GameAudio.stopBgm(); JOptionPane.showMessageDialog(this, "참가자 연결 종료: 게임 중단"); returnToLobby(); });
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
                GameAudio.stopBgm();
                System.out.println("서버와의 연결이 종료되었습니다 (EOF).");
            } catch (Exception e) {
                if (listening && !returningToLobby) {
                    GameAudio.stopBgm();
                    System.out.println("서버와의 연결이 끊어졌습니다. 디버깅");
                    e.printStackTrace();
                }
            }
        }, "client-receive").start();
    }

    private void enterResultViewerMode(List<SketchResultBook> books) {
        roundTimer.stop();
        controlPanel.setVisible(true);
        roundStatus.setText("");
        disposeCurrentGraphics();
        isGameStarted = false;
        isWaitingForSwap = false;
        isResultMode = true;

        votedBooks = new LinkedHashSet<>();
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
        if (!votedBooks.remove(selectedBookIndex)) {
            votedBooks.add(selectedBookIndex);
        }
        buildResultBookButtons();
        updateVoteControls();
    }

    private void submitMyVote() {
        if (!isResultMode || hasSubmittedVote || isVoteFinished) {
            return;
        }
        if (out == null) {
            return;
        }

        try {
            synchronized (out) {
                StringBuilder voteArg = new StringBuilder();
                for (int v : votedBooks) {
                    if (voteArg.length() > 0) {
                        voteArg.append(",");
                    }
                    voteArg.append(v);
                }
                out.writeObject("VOTE_SUBMIT:" + voteArg);
                out.flush();
                out.reset();
            }
            hasSubmittedVote = true;
            buildResultBookButtons();
            updateVoteControls();

        } catch (IOException ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this, "투표 전송 중 오류가 발생했습니다: " + ex.getMessage());
        }
    }

    private void handleVoteResult(List<Integer> winners, int[] counts) {
        isVoteFinished = true;
        winnerBookIndices = new ArrayList<>();
        if (winners != null) {
            for (Integer idx : winners) {
                if (idx != null && idx >= 0 && idx < resultBooks.size()
                        && !winnerBookIndices.contains(idx)) winnerBookIndices.add(idx);
            }
        }
        finalVoteCounts = counts != null ? counts : new int[resultBooks.size()];
        roundTimer.stop();
        controlPanel.setVisible(false);
        updateUIState();
        showWinnerHistory(0);
    }

    // 팝업 대신 1등의 전체 히스토리를 다시 열람한다.
    private void showWinnerHistory(int winnerPosition) {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setOpaque(false);
        JPanel footer = new PaperPanel(new BorderLayout(8, 0));
        JButton lobbyButton = new JButton("로비로 이동");
        styleButton(lobbyButton);
        GameAudio.onClick(lobbyButton, e -> {
            lobbyButton.setEnabled(false);
            returnToLobby();
        });
        footer.add(lobbyButton, BorderLayout.EAST);
        wordLabel.setForeground(new Color(153, 85, 0));
        roundStatus.setText("투표 종료 · 히스토리를 감상한 뒤 로비로 이동하세요");

        if (winnerBookIndices.isEmpty()) {
            wordLabel.setText("투표 종료");
            infoLabel.setText("투표 종료");
            JPanel empty = new PaperPanel(new BorderLayout());
            empty.add(new JLabel("선정된 1등 히스토리가 없습니다.", JLabel.CENTER), BorderLayout.CENTER);
            panel.add(empty, BorderLayout.CENTER);
        } else {
            int position = Math.max(0, Math.min(winnerBookIndices.size() - 1, winnerPosition));
            int bookIndex = winnerBookIndices.get(position);
            SketchResultBook book = resultBooks.get(bookIndex);
            int votes = bookIndex < finalVoteCounts.length ? finalVoteCounts[bookIndex] : 0;
            String word = book.getSecretWord() == null || book.getSecretWord().isEmpty()
                    ? "미상" : book.getSecretWord();
            String owner = book.getOwnerName() == null ? "참가자" : book.getOwnerName();
            boolean tied = winnerBookIndices.size() > 1;
            wordLabel.setText("투표를 가장 많이 받은 주제 - " + votes + "표");
            infoLabel.setText("<html><center>1등 히스토리<br>" + (position + 1)
                    + " / " + winnerBookIndices.size() + "</center></html>");
            panel.add(buildFullHistoryPanel(book, decodedResultImages.get(bookIndex),
                    book.getTextContents(), word, owner), BorderLayout.CENTER);
            if (tied) {
                JPanel navigation = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
                navigation.setOpaque(false);
                JButton previous = new JButton("◀ 이전");
                JButton next = new JButton("다음 ▶");
                styleButton(previous); styleButton(next);
                previous.setEnabled(position > 0);
                next.setEnabled(position + 1 < winnerBookIndices.size());
                GameAudio.onClick(previous, e -> showWinnerHistory(position - 1));
                GameAudio.onClick(next, e -> showWinnerHistory(position + 1));
                navigation.add(previous);
                navigation.add(new JLabel((position + 1) + " / " + winnerBookIndices.size()));
                navigation.add(next);
                footer.add(navigation, BorderLayout.CENTER);
            }
        }
        panel.add(footer, BorderLayout.SOUTH);
        centerCardPanel.removeAll();
        centerCardPanel.add(panel, "WINNER_VIEW");
        cardLayout.show(centerCardPanel, "WINNER_VIEW");
        getContentPane().revalidate();
        getContentPane().repaint();
    }

    private void returnToLobby() {
        GameAudio.stopBgm();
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
            StringBuilder votedWords = new StringBuilder();
            for (int v : votedBooks) {
                if (v >= 0 && v < resultBooks.size()) {
                    if (votedWords.length() > 0) {
                        votedWords.append(", ");
                    }
                    votedWords.append(resultBooks.get(v).getSecretWord());
                }
            }
            voteSelectButton.setText("선택됨: [" + votedWords + "]");
            voteSelectButton.setEnabled(false);
            voteCompleteButton.setText("투표 완료됨");
            voteCompleteButton.setEnabled(false);
        } else {
            boolean isCurrentVoted = votedBooks.contains(selectedBookIndex);
            voteSelectButton.setText(isCurrentVoted ? "✔ 선택됨 (다시 누르면 취소)" : "👍 이 히스토리에 투표");
            voteSelectButton.setEnabled(true);
            voteCompleteButton.setText(votedBooks.isEmpty() ? "✅ 투표 안 하고 완료" : "✅ 투표 완료");
            voteCompleteButton.setEnabled(true);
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
            } else if (votedBooks.contains(i)) {
                labelBuilder.append(" [내 투표]");
            }

            JButton btn = new JButton(labelBuilder.toString());
            styleButton(btn);
            if (isVoteFinished && winnerBookIndices.contains(i)) {
                btn.setBackground(new Color(255, 215, 115));
            } else if (i == selectedBookIndex) {
                btn.setBackground(new Color(251, 224, 148));
            } else if (votedBooks.contains(i)) {
                btn.setBackground(new Color(210, 232, 199));
            }

            GameAudio.onClick(btn, e -> {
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

    private JPanel buildFullHistoryPanel(SketchResultBook book, List<BufferedImage> imgs,
                                         List<String> texts, String answerWord, String ownerLabel) {
        JPanel panel = new PaperPanel(new BorderLayout(0, 8));

        JLabel title = new JLabel(ownerLabel + "님의 스케치북  ·  제시어 [" + answerWord + "]", JLabel.CENTER);
        title.setFont(new Font("맑은 고딕", Font.BOLD, 17));
        title.setForeground(INK);

        JPanel entries = new JPanel();
        entries.setLayout(new BoxLayout(entries, BoxLayout.Y_AXIS));
        entries.setBackground(new Color(246, 236, 205));
        entries.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        int pageCount = Math.max(imgs != null ? imgs.size() : 0, texts != null ? texts.size() : 0);
        int width = Math.max(160, Math.min(420, centerCardPanel.getWidth() - 85));

        for (int page = 0; page < pageCount; page++) {
            boolean drawing = page % 2 == 1;
            BufferedImage img = (imgs != null && page < imgs.size()) ? imgs.get(page) : null;
            String text = (texts != null && page < texts.size()) ? texts.get(page) : null;

            JPanel row = new JPanel(new FlowLayout(drawing ? FlowLayout.RIGHT : FlowLayout.LEFT, 0, 0));
            row.setOpaque(false);
            JPanel bubble = new JPanel(new BorderLayout(0, 5));
            bubble.setBackground(new Color(255, 250, 233));
            bubble.setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));

            List<String> authors = book.getAuthorNames();
            String authorName = (authors != null && page < authors.size()) ? authors.get(page) : "";
            JLabel author = new JLabel(authorName);
            author.setForeground(INK);
            bubble.add(author, BorderLayout.NORTH);

            if (drawing && img != null) {
                int height = Math.max(1, (int) ((double) width * img.getHeight() / img.getWidth()));
                bubble.add(new JLabel(new ImageIcon(img.getScaledInstance(width, height, Image.SCALE_SMOOTH))),
                        BorderLayout.CENTER);
            } else {
                JTextArea ta = new JTextArea(text == null || text.trim().isEmpty() ? "(미입력)" : text);
                ta.setEditable(false);
                ta.setLineWrap(true);
                ta.setWrapStyleWord(true);
                ta.setOpaque(false);
                ta.setFont(new Font("맑은 고딕", Font.BOLD, 18));
                ta.setForeground(INK);
                ta.setSize(width, Short.MAX_VALUE);
                ta.setPreferredSize(new Dimension(width, Math.max(32, ta.getPreferredSize().height)));
                bubble.add(ta, BorderLayout.CENTER);
            }

            row.add(bubble);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
            entries.add(row);
            entries.add(Box.createVerticalStrut(12));
        }

        JScrollPane scroll = new JScrollPane(entries, JScrollPane.VERTICAL_SCROLLBAR_ALWAYS,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(0));

        panel.add(title, BorderLayout.NORTH);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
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

        JPanel slideViewPanel = buildFullHistoryPanel(book, imgs, texts, answerWord, ownerLabel);

        centerCardPanel.removeAll();
        centerCardPanel.add(slideViewPanel, "RESULT_VIEW");
        cardLayout.show(centerCardPanel, "RESULT_VIEW");

        if (prevPageButton != null) {
            prevPageButton.setVisible(false);
        }
        if (nextPageButton != null) {
            nextPageButton.setVisible(false);
        }
        if (resultPageCounterLabel != null) {
            resultPageCounterLabel.setText("전체 " + pageCount + "장");
        }
        if (infoLabel != null) {
            infoLabel.setText("<html><center>결과 열람<br>[" + answerWord + "]<br>"
                    + "전체 " + pageCount + "장</center></html>");
        }

        centerCardPanel.revalidate();
        centerCardPanel.repaint();
    }

    private void showHistoryReady(boolean canPlay) {
        if (returningToLobby) return;
        historyBook = -1;
        controlPanel.setVisible(false);
        wordLabel.setText("스케치북 결과 발표");
        JPanel panel = new PaperPanel(new GridBagLayout());
        JPanel inner = new JPanel(new GridLayout(0,1,0,12));
        inner.setOpaque(false);
        JLabel hint = new JLabel(canPlay ? "재생 버튼을 눌러주세요" : "방장의 재생을 기다리는 중", JLabel.CENTER);
        hint.setForeground(INK);
        JButton play = new JButton("▶ 재생");
        styleButton(play); play.setPreferredSize(new Dimension(160,55));
        play.setEnabled(canPlay);
        GameAudio.onClick(play, e -> {
            try {
                synchronized(out) {out.writeObject("PLAY_HISTORY");out.flush();out.reset();}
                play.setEnabled(false); hint.setText("재생 준비 중...");
            } catch(IOException ex) {hint.setText("전송 실패. 다시 시도하세요.");}
        });
        inner.add(play); inner.add(hint); panel.add(inner);
        centerCardPanel.removeAll(); centerCardPanel.add(panel,"HISTORY_READY");
        cardLayout.show(centerCardPanel,"HISTORY_READY"); centerCardPanel.revalidate(); centerCardPanel.repaint();
    }

    private void appendHistory(BufferedImage img, SketchMessage msg) {
        if(returningToLobby) return;
        int book = msg.getSlideBookIndex(), page = msg.getSlidePageIndex();
        if(historyBook != book) {
            historyBook = book;
            JPanel panel = new PaperPanel(new BorderLayout(0,8));
            historyTitle = new JLabel(msg.getOwnerName()+"님의 스케치북", JLabel.CENTER);
            historyTitle.setFont(new Font("맑은 고딕",Font.BOLD,17)); historyTitle.setForeground(INK);
            historyEntries = new JPanel(); historyEntries.setLayout(new BoxLayout(historyEntries,BoxLayout.Y_AXIS));
            historyEntries.setBackground(new Color(246,236,205));
            historyEntries.setBorder(BorderFactory.createEmptyBorder(12,12,12,12));
            historyScroll = new JScrollPane(historyEntries, JScrollPane.VERTICAL_SCROLLBAR_ALWAYS,JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            historyScroll.getVerticalScrollBar().setUnitIncrement(20);
            panel.add(historyTitle,BorderLayout.NORTH); panel.add(historyScroll,BorderLayout.CENTER);
            historyFooter = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
            historyFooter.setOpaque(false);
            panel.add(historyFooter, BorderLayout.SOUTH);
            centerCardPanel.removeAll(); centerCardPanel.add(panel,"HISTORY_VIEW"); cardLayout.show(centerCardPanel,"HISTORY_VIEW");
        }
        wordLabel.setText("스케치북 "+(book+1)+" / "+msg.getTotalRounds());
        roundStatus.setText("히스토리 감상 중 · "+(page+1)+" / "+msg.getTotalRounds());
        boolean drawing = page%2==1;
        JPanel row = new JPanel(new FlowLayout(drawing?FlowLayout.RIGHT:FlowLayout.LEFT,0,0)); row.setOpaque(false);
        JPanel bubble = new JPanel(new BorderLayout(0,5)); bubble.setBackground(new Color(255,250,233));
        bubble.setBorder(BorderFactory.createEmptyBorder(9,12,9,12));
        JLabel author=new JLabel(msg.getAuthorName()); author.setForeground(INK); bubble.add(author,BorderLayout.NORTH);
        int width=Math.max(160,Math.min(420,centerCardPanel.getWidth()-85));
        if(drawing && img!=null) {
            int height=Math.max(1,(int)((double)width*img.getHeight()/img.getWidth()));
            JLabel picture=new JLabel(new ImageIcon(img.getScaledInstance(width,height,Image.SCALE_SMOOTH))); bubble.add(picture,BorderLayout.CENTER);
        } else {
            String value=msg.getSecretWord();
            JTextArea text=new JTextArea(value==null||value.trim().isEmpty()?"(미입력)":value);
            text.setEditable(false);text.setLineWrap(true);text.setWrapStyleWord(true);text.setOpaque(false);text.setFont(new Font("맑은 고딕",Font.BOLD,18));text.setForeground(INK);
            text.setSize(width,Short.MAX_VALUE); text.setPreferredSize(new Dimension(width,Math.max(32,text.getPreferredSize().height))); bubble.add(text,BorderLayout.CENTER);
        }
        row.add(bubble);row.setMaximumSize(new Dimension(Integer.MAX_VALUE,row.getPreferredSize().height));
        historyEntries.add(row);historyEntries.add(Box.createVerticalStrut(12));
        centerCardPanel.revalidate();historyEntries.revalidate();centerCardPanel.repaint();
        JScrollPane current=historyScroll;
        SwingUtilities.invokeLater(() -> {current.validate();JScrollBar bar=current.getVerticalScrollBar();bar.setValue(bar.getMaximum());});
    }

    private void showNextHistoryButton(SketchMessage msg) {
        if (returningToLobby || isResultMode || historyFooter == null
                || historyBook != msg.getSlideBookIndex()) return;
        historyFooter.removeAll();
        if (msg.isCompleted()) {
            JButton next = new JButton("다음 주제로 ▶");
            styleButton(next);
            final int finishedBook = historyBook;
            GameAudio.onClick(next, e -> {
                next.setEnabled(false);
                try {
                    synchronized (out) {
                        out.writeObject("NEXT_HISTORY:" + finishedBook);
                        out.flush(); out.reset();
                    }
                    roundStatus.setText("다음 주제 재생 준비 중");
                } catch (IOException ex) {
                    next.setEnabled(true);
                    roundStatus.setText("전송 실패. 다시 시도하세요.");
                }
            });
            historyFooter.add(next);
            roundStatus.setText("다음 주제로 버튼을 눌러주세요");
        } else {
            JLabel waiting = new JLabel("방장이 다음 주제로 넘어가기를 기다리는 중");
            waiting.setForeground(INK);
            historyFooter.add(waiting);
            roundStatus.setText("다음 주제 대기 중");
        }
        historyFooter.revalidate();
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

        String text = guessField.getText().trim();
        textPagesContent.set(myCurrentWriteIndex, text);
        BufferedImage img = sketchBook.get(myCurrentWriteIndex);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE); g.fillRect(0,0,img.getWidth(),img.getHeight());
        g.setColor(Color.BLACK); g.setFont(new Font("SansSerif",Font.BOLD,24));
        FontMetrics fm = g.getFontMetrics();
        g.drawString(text, Math.max(20,(img.getWidth()-fm.stringWidth(text))/2), img.getHeight()/2); g.dispose();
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
            BufferedImage previous = index > 0 ? sketchBook.get(index-1) : null;
            JPanel picture = new JPanel() {
                protected void paintComponent(Graphics g) {
                    super.paintComponent(g);
                    if (previous != null) {
                        double scale = Math.min((double)getWidth()/previous.getWidth(), (double)getHeight()/previous.getHeight());
                        int w=(int)(previous.getWidth()*scale), h=(int)(previous.getHeight()*scale);
                        g.drawImage(previous,(getWidth()-w)/2,(getHeight()-h)/2,w,h,this);
                    }
                }
            };
            picture.setBackground(Color.WHITE);
            if (index == 0) {
                JLabel hint = new JLabel("첫 제시어를 아래 입력칸에 적고 제출하세요.", JLabel.CENTER);
                hint.setFont(new Font("SansSerif", Font.BOLD, 20));
                hint.setForeground(INK);
                picture.setLayout(new BorderLayout());
                picture.add(hint, BorderLayout.CENTER);
            }
            panel.add(picture, BorderLayout.CENTER);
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
            infoLabel.setText("라운드 " + (myCurrentWriteIndex + 1) + " / " + Math.max(1, totalRounds));
        }
    }

    private void updateUIState() {
        guessField.setEnabled(isGameStarted && !isWaitingForSwap && !isResultMode);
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
            place("bgm", r, .025, .065, .055, .065);
            place("info", r, .025, .15, .145, .09);
            place("palette", r, .035, .28, .135, .43);
            place("topic", r, .19, .15, .59, .075);
            // 히스토리 재생 중에는 숨겨진 하단 조작 영역 일부까지 확장한다.
            boolean historyPlaying = historyBook >= 0 && !isResultMode
                    && controlPanel != null && !controlPanel.isVisible();
            place("canvas", r, .19, .235, .59, (historyPlaying || isVoteFinished) ? .61 : .51);
            place("controls", r, .19, .755, .59, .15);
            place("tools", r, .81, .24, .16, .19);
            place("clock", r, .83, .08, .12, .15);
            place("status", r, .19, .91, .59, .045);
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

    // 같은 크기의 벡터 아이콘을 사용하여 음소거 전환 시 배치가 변하지 않는다.
    private static final class SpeakerIcon implements Icon {
        private final boolean muted;

        SpeakerIcon(boolean muted) { this.muted = muted; }
        public int getIconWidth() { return 30; }
        public int getIconHeight() { return 30; }

        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D gg = (Graphics2D) g.create();
            gg.translate(x, y);
            gg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            gg.setColor(new Color(255, 246, 219));
            gg.fillPolygon(new int[]{2, 8, 15, 15, 8, 2},
                    new int[]{11, 11, 5, 25, 19, 19}, 6);
            gg.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            if (muted) {
                gg.drawLine(20, 11, 28, 19);
                gg.drawLine(28, 11, 20, 19);
            } else {
                gg.drawArc(12, 9, 12, 12, -45, 90);
                gg.drawArc(8, 3, 22, 24, -45, 90);
            }
            gg.dispose();
        }
    }

    // 기존 PaperPanel의 종이 질감을 버튼에도 적용한다.
    private class PaperButton extends JButton {
        PaperButton(String text) {
            super(text);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setRolloverEnabled(true);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D gg = (Graphics2D) g.create();
            gg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            java.awt.geom.RoundRectangle2D shape = new java.awt.geom.RoundRectangle2D.Float(
                    1, 1, Math.max(0, getWidth()-3), Math.max(0, getHeight()-3), 12, 12);
            Color color = !isEnabled() ? new Color(194, 184, 153)
                    : getModel().isPressed() ? new Color(215, 181, 109)
                    : getModel().isRollover() ? new Color(251, 228, 168)
                    : new Color(236, 205, 135);
            gg.setColor(color);
            gg.fill(shape);
            gg.setPaint(new TexturePaint(grain, new Rectangle(0, 0, 128, 128)));
            gg.fill(shape);
            gg.setColor(EDGE);
            gg.draw(shape);
            gg.dispose();
            super.paintComponent(g);
        }
    }

    private void styleButton(JButton button) {
        button.setFont(new Font("SansSerif", Font.BOLD, 13));
        button.setForeground(INK);
        button.setBackground(button instanceof PaperButton ? new Color(236, 205, 135) : new Color(250, 227, 230));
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