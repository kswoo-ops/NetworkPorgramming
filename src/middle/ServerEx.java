package middle;

import java.io.*;
import java.net.*;
import java.util.*;

public class ServerEx {
    private static final int PORT = 5000;
    private static final List<ClientHandler> clients = new ArrayList<>();
    private static final String[] WORDS = {
            "감자", "김치", "아이스크림", "바나나", "자전거", "컴퓨터", "축구공", "피아노"
    };

    private static ClientHandler host = null;
    private static boolean gameInProgress = false;
    private static boolean votingInProgress = false;
    private static List<SketchResultBook> lastResultBooks = new ArrayList<>();

    public static void main(String[] args) {
        System.out.println("텔레스트레이션 릴레이 서버 시작... (포트: " + PORT + ")");
        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            while (true) {
                Socket socket = serverSocket.accept();
                ClientHandler handler = new ClientHandler(socket);
                synchronized (clients) {
                    clients.add(handler);
                }
                handler.start();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private static void sendToClient(ClientHandler c, Object obj) {
        if (c == null || c.writer == null || obj == null) {
            return;
        }
        synchronized (c.writer) {
            try {
                c.writer.writeObject(obj);
                c.writer.flush();
                c.writer.reset();
            } catch (IOException e) {
                System.out.println("[전송 실패] " + c.nickName + " : " + e.getMessage());
                c.closeQuietly();
            }
        }
    }

    private static void sendLobbyStateTo(ClientHandler target) {
        if (target == null || !target.joined) {
            return;
        }
        String userListMsg;
        String hostMsg;

        synchronized (clients) {
            StringBuilder sb = new StringBuilder("USERS:");
            for (ClientHandler c : clients) {
                if (!c.joined) continue;
                if (sb.length() > 6) {
                    sb.append(",");
                }
                sb.append(c.nickName).append("=").append(c.isReady ? "1" : "0");
            }
            userListMsg = sb.toString();
            hostMsg = (host != null && host.joined) ? "HOST:" + host.nickName : null;
        }

        if (hostMsg != null) {
            sendToClient(target, hostMsg);
        }
        sendToClient(target, userListMsg);
    }

    // 모든 접속자에게 현재 플레이어 목록("이름=0/1")과 방장("HOST:이름")을 브로드캐스트
    public static void broadcastUserList() {
        List<ClientHandler> snapshot;
        String userListMsg;
        String hostMsg;

        synchronized (clients) {
            StringBuilder sb = new StringBuilder("USERS:");
            for (ClientHandler c : clients) {
                if (!c.joined) continue;
                if (sb.length() > 6) {
                    sb.append(",");
                }
                sb.append(c.nickName).append("=").append(c.isReady ? "1" : "0");
            }
            userListMsg = sb.toString();
            hostMsg = (host != null && host.joined) ? "HOST:" + host.nickName : null;
            snapshot = new ArrayList<>(clients);
        }

        for (ClientHandler c : snapshot) {
            if (!c.joined) continue;
            if (hostMsg != null) {
                sendToClient(c, hostMsg);
            }
            sendToClient(c, userListMsg);
        }
    }

    private static List<ClientHandler> getJoinedSnapshot() {
        List<ClientHandler> joinedList = new ArrayList<>();
        synchronized (clients) {
            for (ClientHandler c : clients) {
                if (c.joined) {
                    joinedList.add(c);
                }
            }
        }
        return joinedList;
    }

    private static String findNickById(List<ClientHandler> players, String ownerId, String fallbackWord) {
        if (ownerId != null) {
            for (ClientHandler c : players) {
                if (ownerId.equals(c.clientId)) {
                    return c.nickName;
                }
            }
        }
        return fallbackWord != null ? fallbackWord : "알 수 없음";
    }

    private static void checkAndBroadcastVoteProgress() {
        List<ClientHandler> snapshot;
        int totalVoters = 0;
        int submittedCount = 0;
        boolean allVoted = false;
        int[] counts = null;
        List<Integer> winners = null;

        synchronized (clients) {
            if (!votingInProgress || lastResultBooks.isEmpty()) {
                return;
            }

            snapshot = new ArrayList<>();
            for (ClientHandler c : clients) {
                if (c.joined) {
                    snapshot.add(c);
                    totalVoters++;
                    if (c.voteSubmitted) {
                        submittedCount++;
                    }
                }
            }

            if (totalVoters == 0) {
                votingInProgress = false;
                return;
            }

            if (submittedCount == totalVoters) {
                allVoted = true;
                votingInProgress = false;
                gameInProgress = false;

                int bookCount = lastResultBooks.size();
                counts = new int[bookCount];
                for (ClientHandler c : snapshot) {
                    if (c.votedBookIndex >= 0 && c.votedBookIndex < bookCount) {
                        counts[c.votedBookIndex]++;
                    }
                }

                int maxVotes = -1;
                for (int v : counts) {
                    if (v > maxVotes) {
                        maxVotes = v;
                    }
                }

                winners = new ArrayList<>();
                for (int i = 0; i < bookCount; i++) {
                    if (counts[i] == maxVotes) {
                        winners.add(i);
                    }
                }

                for (ClientHandler c : clients) {
                    c.isReady = false;
                    c.readyToSwap = false;
                    c.votedBookIndex = -1;
                    c.voteSubmitted = false;
                }
            }
        }

        String statusMsg = "VOTE_STATUS:" + submittedCount + "," + totalVoters;
        for (ClientHandler c : snapshot) {
            sendToClient(c, statusMsg);
        }

        if (allVoted) {
            SketchMessage resultMsg = new SketchMessage("VOTE_RESULT", null);
            resultMsg.setWinnerIndices(winners);
            resultMsg.setVoteCounts(counts);

            for (ClientHandler c : snapshot) {
                sendToClient(c, resultMsg);
            }
            ServerEx.broadcastUserList();
            System.out.println("[투표 종료] 1등 인덱스: " + winners + ", 득표수: " + Arrays.toString(counts));
        }
    }

    public static class ClientHandler extends Thread {
        private Socket socket;
        private ObjectInputStream reader;
        private ObjectOutputStream writer;

        private String clientId = UUID.randomUUID().toString();
        private String nickName = "손님";
        private boolean joined = false;
        private List<byte[]> currentBookPages = new ArrayList<>();
        private List<String> currentTextContents = new ArrayList<>();
        private String currentBookOwnerId;
        private String currentOriginWord = "";
        private boolean isReady = false;
        private boolean readyToSwap = false;
        private int votedBookIndex = -1;
        private boolean voteSubmitted = false;
        public boolean isSlideReady = false;

        public ClientHandler(Socket socket) {
            this.socket = socket;
            this.currentBookOwnerId = this.clientId;
        }

        private void closeQuietly() {
            try {
                if (socket != null && !socket.isClosed()) {
                    socket.close();
                }
            } catch (IOException ignored) {
            }
        }

        private void tryStartGame() {
            List<ClientHandler> snapshot;
            synchronized (clients) {
                if (this != host) {
                    sendToClient(this, "NOTIFY:방장만 게임을 시작할 수 있습니다.");
                    return;
                }

                snapshot = new ArrayList<>();
                for (ClientHandler c : clients) {
                    if (c.joined) {
                        snapshot.add(c);
                    }
                }

                if (snapshot.size() < 2) {
                    sendToClient(this, "NOTIFY:게임을 시작하려면 최소 2명 이상 필요합니다.");
                    return;
                }

                for (ClientHandler c : snapshot) {
                    if (c != host && !c.isReady) {
                        sendToClient(this, "NOTIFY:아직 준비하지 않은 참가자가 있습니다.");
                        return;
                    }
                }

                gameInProgress = true;
                votingInProgress = false;
                lastResultBooks.clear();
            }

            Random rand = new Random();
            int totalPlayers = snapshot.size();
            System.out.println("[게임 시작] 총 " + totalPlayers + "명 참여 (방장: " + nickName + ")");

            for (int i = 0; i < totalPlayers; i++) {
                ClientHandler c = snapshot.get(i);
                String assignedWord = WORDS[rand.nextInt(WORDS.length)];

                c.currentBookOwnerId = c.clientId;
                c.currentOriginWord = assignedWord;
                c.currentBookPages = new ArrayList<>();
                c.currentTextContents = new ArrayList<>();
                c.readyToSwap = false;
                c.votedBookIndex = -1;
                c.voteSubmitted = false;

                SketchMessage startMsg = new SketchMessage(
                        "GAME_START", c.currentBookPages, 0, c.currentBookOwnerId);
                startMsg.setSecretWord(assignedWord);
                sendToClient(c, startMsg);
            }
        }

        @Override
        public void run() {
            try {
                writer = new ObjectOutputStream(socket.getOutputStream());
                writer.flush();
                writer.reset();
                reader = new ObjectInputStream(socket.getInputStream());

                Object obj;
                while ((obj = reader.readObject()) != null) {
                    if (obj instanceof String) {
                        String msgStr = (String) obj;

                        // 1. 접속 시 "JOIN:닉네임" 처리
                        if (msgStr.startsWith("JOIN:")) {
                            String parsedNick = msgStr.substring(5).trim();
                            String error = null;

                            if (parsedNick.isEmpty()) {
                                error = "닉네임이 비어 있습니다.";
                            } else if (parsedNick.contains(":") || parsedNick.contains(",")) {
                                error = "사용할 수 없는 문자가 있습니다.";
                            } else {
                                synchronized (clients) {
                                    for (ClientHandler c : clients) {
                                        if (c.joined && parsedNick.equals(c.nickName)) {
                                            error = "이미 사용 중인 닉네임입니다.";
                                            break;
                                        }
                                    }
                                }
                            }

                            if (error != null) {
                                sendToClient(this, "JOIN_FAIL:" + error);
                                continue;
                            }

                            this.nickName = parsedNick;
                            this.joined = true;
                            synchronized (clients) {
                                if (host == null) {
                                    host = this;
                                }
                            }

                            sendToClient(this, "JOIN_OK");
                            System.out.println("[접속 성공] " + nickName);
                            ServerEx.broadcastUserList();
                        } else if (!this.joined) {
                            // JOIN 전에는 다른 메시지 무시
                        }
                        // 로비 복귀/재진입 시 출석부 및 방장 동기화
                        else if ("LOBBY_SYNC".equals(msgStr)) {
                            ServerEx.sendLobbyStateTo(this);
                        }
                        // 2. 대기실 채팅 처리
                        else if (msgStr.startsWith("CHAT:")) {
                            String chatContent = msgStr.substring(5);
                            String broadcastChat = "CHAT:" + nickName + ":" + chatContent;
                            for (ClientHandler c : getJoinedSnapshot()) {
                                sendToClient(c, broadcastChat);
                            }
                        }
                        // 3. 게임 준비 완료 처리 (방장 제외 참가자)
                        else if ("PLAYER_READY".equals(msgStr)) {
                            synchronized (clients) {
                                if (this != host) {
                                    this.isReady = true;
                                }
                            }
                            ServerEx.broadcastUserList();
                        }
                        // 4. 게임 준비 취소 처리 (방장 제외 참가자)
                        else if ("PLAYER_UNREADY".equals(msgStr)) {
                            synchronized (clients) {
                                if (this != host) {
                                    this.isReady = false;
                                }
                            }
                            ServerEx.broadcastUserList();
                        }
                        // 5. 방장의 게임 시작 요청 처리
                        else if ("START_GAME".equals(msgStr)) {
                            tryStartGame();
                        }
                        // 6. 결과 히스토리 투표 완료 처리
                        else if (msgStr.startsWith("VOTE_SUBMIT:")) {
                            try {
                                int chosenIdx = Integer.parseInt(msgStr.substring(12).trim());
                                boolean accepted = false;
                                synchronized (clients) {
                                    if (votingInProgress && !this.voteSubmitted
                                            && chosenIdx >= 0 && chosenIdx < lastResultBooks.size()) {
                                        this.votedBookIndex = chosenIdx;
                                        this.voteSubmitted = true;
                                        accepted = true;
                                    }
                                }
                                if (accepted) {
                                    System.out.println("[투표 완료] " + nickName + " -> " + (chosenIdx + 1) + "번 히스토리");
                                    ServerEx.checkAndBroadcastVoteProgress();
                                }
                            } catch (NumberFormatException ignored) {
                            }
                        }

                    } else if (obj instanceof SketchMessage) {
                        if (!this.joined) continue;
                        SketchMessage msg = (SketchMessage) obj;

                        if ("PASS_PAGE".equals(msg.getType())) {
                            this.currentBookPages = (msg.getAllPagesData() != null)
                                    ? new ArrayList<>(msg.getAllPagesData())
                                    : new ArrayList<>();
                            this.currentTextContents = (msg.getTextContents() != null)
                                    ? new ArrayList<>(msg.getTextContents())
                                    : new ArrayList<>();
                            if (msg.getOwnerId() != null) {
                                this.currentBookOwnerId = msg.getOwnerId();
                            }
                            this.readyToSwap = true;

                            List<ClientHandler> snapshot = getJoinedSnapshot();
                            boolean allReady = !snapshot.isEmpty();
                            for (ClientHandler c : snapshot) {
                                if (!c.readyToSwap) {
                                    allReady = false;
                                    break;
                                }
                            }

                            if (allReady) {
                                int size = snapshot.size();

                                class BookUnit {
                                    final List<byte[]> pages;
                                    final List<String> texts;
                                    final String ownerId;
                                    final String originWord;

                                    BookUnit(List<byte[]> p, List<String> t, String o, String w) {
                                        pages = p;
                                        texts = t;
                                        ownerId = o;
                                        originWord = w;
                                    }
                                }

                                BookUnit[] incoming = new BookUnit[size];
                                for (int i = 0; i < size; i++) {
                                    ClientHandler c = snapshot.get(i);
                                    incoming[i] = new BookUnit(
                                            c.currentBookPages, c.currentTextContents,
                                            c.currentBookOwnerId, c.currentOriginWord);
                                }

                                BookUnit[] rotated = new BookUnit[size];
                                for (int i = 0; i < size; i++) {
                                    int nextIndex = (i + 1) % size;
                                    rotated[nextIndex] = incoming[i];
                                }

                                boolean isAllGameCompleted = true;

                                for (int i = 0; i < size; i++) {
                                    ClientHandler c = snapshot.get(i);
                                    BookUnit u = rotated[i];
                                    c.currentBookPages = u.pages;
                                    c.currentTextContents = u.texts;
                                    c.currentBookOwnerId = u.ownerId;
                                    c.currentOriginWord = u.originWord;

                                    boolean isCompleted = u.ownerId != null && u.ownerId.equals(c.clientId);
                                    if (!isCompleted) {
                                        isAllGameCompleted = false;
                                    }

                                    int nextPageIndex = u.pages.size();

                                    SketchMessage outMsg = new SketchMessage(
                                            "RECEIVE_BOOK", u.pages, nextPageIndex, u.ownerId);
                                    outMsg.setCompleted(isCompleted);
                                    outMsg.setTextContents(u.texts);
                                    outMsg.setSecretWord(u.originWord);

                                    c.readyToSwap = false;
                                    sendToClient(c, outMsg);
                                }

                                if (isAllGameCompleted) {
                                    List<SketchResultBook> books = new ArrayList<>();
                                    for (int i = 0; i < size; i++) {
                                        BookUnit u = rotated[i];
                                        String ownerNick = findNickById(snapshot, u.ownerId, "참가자" + (i + 1));
                                        books.add(new SketchResultBook(
                                                u.ownerId,
                                                ownerNick,
                                                u.originWord,
                                                u.pages,
                                                u.texts));
                                    }

                                    synchronized (clients) {
                                        lastResultBooks = new ArrayList<>(books);
                                        votingInProgress = true;
                                        for (ClientHandler c : clients) {
                                            c.isReady = false;
                                            c.readyToSwap = false;
                                            c.votedBookIndex = -1;
                                            c.voteSubmitted = false;
                                        }
                                    }

                                    SketchMessage resultsMsg = new SketchMessage("GAME_RESULTS", null);
                                    resultsMsg.setCompleted(true);
                                    resultsMsg.setResultBooks(books);

                                    for (ClientHandler c : snapshot) {
                                        sendToClient(c, resultsMsg);
                                    }

                                    gameInProgress = false;
                                    ServerEx.broadcastUserList();
                                    ServerEx.checkAndBroadcastVoteProgress();
                                }
                            } else {
                                sendToClient(this, "NOTIFY:모든 참가자가 페이지 작성을 마칠 때까지 대기 중입니다...");
                            }
                        }
                    }
                }
            } catch (EOFException e) {
                System.out.println("[연결 종료 - EOF] " + nickName);
            } catch (Exception e) {
                System.out.println("[연결 종료 - 오류] " + nickName);
                e.printStackTrace();
            } finally {
                boolean needBroadcast = false;
                boolean needVoteRecheck = false;
                synchronized (clients) {
                    clients.remove(this);
                    if (host == this) {
                        host = null;
                        for (ClientHandler c : clients) {
                            if (c.joined) {
                                host = c;
                                host.isReady = false;
                                break;
                            }
                        }
                        if (host != null) {
                            System.out.println("[방장 변경] " + host.nickName);
                        }
                    }
                    if (this.joined) {
                        needBroadcast = true;
                        needVoteRecheck = votingInProgress;
                        boolean anyJoined = false;
                        for (ClientHandler c : clients) {
                            if (c.joined) {
                                anyJoined = true;
                                break;
                            }
                        }
                        if (!anyJoined) {
                            gameInProgress = false;
                            votingInProgress = false;
                        }
                    }
                }
                closeQuietly();
                if (needBroadcast) {
                    System.out.println("[퇴장] " + nickName);
                    ServerEx.broadcastUserList();
                }
                if (needVoteRecheck) {
                    ServerEx.checkAndBroadcastVoteProgress();
                }
            }
        }
    }
}