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
        private boolean isReady = false;
        private boolean readyToSwap = false;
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
            }

            Random rand = new Random();
            int totalPlayers = snapshot.size();
            System.out.println("[게임 시작] 총 " + totalPlayers + "명 참여 (방장: " + nickName + ")");

            for (int i = 0; i < totalPlayers; i++) {
                ClientHandler c = snapshot.get(i);
                String assignedWord = WORDS[rand.nextInt(WORDS.length)];

                c.currentBookOwnerId = c.clientId;
                c.currentBookPages = new ArrayList<>();
                c.currentTextContents = new ArrayList<>();
                c.readyToSwap = false;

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

                                    BookUnit(List<byte[]> p, List<String> t, String o) {
                                        pages = p;
                                        texts = t;
                                        ownerId = o;
                                    }
                                }

                                BookUnit[] incoming = new BookUnit[size];
                                for (int i = 0; i < size; i++) {
                                    ClientHandler c = snapshot.get(i);
                                    incoming[i] = new BookUnit(
                                            c.currentBookPages, c.currentTextContents, c.currentBookOwnerId);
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

                                    boolean isCompleted = u.ownerId != null && u.ownerId.equals(c.clientId);
                                    if (!isCompleted) {
                                        isAllGameCompleted = false;
                                    }

                                    int nextPageIndex = u.pages.size();

                                    SketchMessage outMsg = new SketchMessage(
                                            "RECEIVE_BOOK", u.pages, nextPageIndex, u.ownerId);
                                    outMsg.setCompleted(isCompleted);
                                    outMsg.setTextContents(u.texts);

                                    c.readyToSwap = false;
                                    sendToClient(c, outMsg);
                                }

                                if (isAllGameCompleted) {
                                    new java.util.Timer().schedule(new java.util.TimerTask() {
                                        private int currentBookIdx = 0;
                                        private int currentPageIdx = 0;

                                        @Override
                                        public void run() {
                                            List<ClientHandler> slideSnapshot = getJoinedSnapshot();
                                            if (slideSnapshot.isEmpty()) {
                                                gameInProgress = false;
                                                this.cancel();
                                                return;
                                            }

                                            if (currentBookIdx >= slideSnapshot.size()) {
                                                SketchMessage endMsg = new SketchMessage("SLIDE_END", null);
                                                for (ClientHandler c : slideSnapshot) {
                                                    sendToClient(c, endMsg);
                                                }
                                                gameInProgress = false;
                                                synchronized (clients) {
                                                    for (ClientHandler c : clients) {
                                                        c.isReady = false;
                                                        c.readyToSwap = false;
                                                    }
                                                }
                                                ServerEx.broadcastUserList();
                                                this.cancel();
                                                return;
                                            }

                                            ClientHandler targetClient = slideSnapshot.get(currentBookIdx);
                                            List<byte[]> pages = targetClient.currentBookPages;

                                            if (pages != null && currentPageIdx < pages.size()) {
                                                byte[] pageImgBytes = pages.get(currentPageIdx);
                                                if (pageImgBytes != null && pageImgBytes.length > 0) {
                                                    SketchMessage slideMsg = new SketchMessage("SHOW_SLIDE", pageImgBytes);
                                                    slideMsg.setOwnerId(targetClient.clientId);
                                                    slideMsg.setSlideInfo(currentBookIdx, currentPageIdx, pages.size());

                                                    for (ClientHandler c : slideSnapshot) {
                                                        sendToClient(c, slideMsg);
                                                    }
                                                }
                                                currentPageIdx++;
                                            } else {
                                                currentPageIdx = 0;
                                                currentBookIdx++;
                                            }
                                        }
                                    }, 5000, 1500);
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
                        boolean anyJoined = false;
                        for (ClientHandler c : clients) {
                            if (c.joined) {
                                anyJoined = true;
                                break;
                            }
                        }
                        if (!anyJoined) {
                            gameInProgress = false;
                        }
                    }
                }
                closeQuietly();
                if (needBroadcast) {
                    System.out.println("[퇴장] " + nickName);
                    ServerEx.broadcastUserList();
                }
            }
        }
    }
}