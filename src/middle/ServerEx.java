package middle;

import java.io.*;
import java.net.*;
import java.util.*;

public class ServerEx {
    private static final int PORT = 5000;
    private static final List<ClientHandler> clients = new ArrayList<>();
    private static final Map<String, GameRoom> rooms = new LinkedHashMap<>();
    private static final String[] WORDS = {
            "감자", "김치", "아이스크림", "바나나", "자전거", "컴퓨터", "축구공", "피아노"
    };

    private static class GameRoom {
        final String roomId;
        final String roomName;
        final int maxPlayers;
        ClientHandler host;
        final List<ClientHandler> members = new ArrayList<>();
        boolean gameInProgress = false;
        boolean votingInProgress = false;
        List<SketchResultBook> lastResultBooks = new ArrayList<>();

        GameRoom(String roomId, String roomName, int maxPlayers, ClientHandler creator) {
            this.roomId = roomId;
            this.roomName = roomName;
            this.maxPlayers = maxPlayers;
            this.host = creator;
            this.members.add(creator);
            creator.currentRoom = this;
            creator.isReady = false;
        }

        RoomInfo toInfo() {
            return new RoomInfo(
                    roomId,
                    roomName,
                    host != null ? host.nickName : "없음",
                    members.size(),
                    maxPlayers,
                    gameInProgress || votingInProgress
            );
        }
    }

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

    private static List<RoomInfo> getRoomInfoSnapshot() {
        List<RoomInfo> list = new ArrayList<>();
        synchronized (clients) {
            for (GameRoom room : rooms.values()) {
                list.add(room.toInfo());
            }
        }
        return list;
    }

    private static void sendRoomListTo(ClientHandler target) {
        SketchMessage msg = new SketchMessage("ROOM_LIST", null);
        msg.setRoomList(getRoomInfoSnapshot());
        sendToClient(target, msg);
    }

    private static void broadcastRoomList() {
        List<ClientHandler> targets;
        SketchMessage msg = new SketchMessage("ROOM_LIST", null);
        synchronized (clients) {
            msg.setRoomList(getRoomInfoSnapshot());
            targets = new ArrayList<>();
            for (ClientHandler c : clients) {
                if (c.joined && c.currentRoom == null) {
                    targets.add(c);
                }
            }
        }
        for (ClientHandler c : targets) {
            sendToClient(c, msg);
        }
    }

    public static void broadcastRoomUsers(GameRoom room) {
        if (room == null) return;
        List<ClientHandler> snapshot;
        String userListMsg;
        String hostMsg;

        synchronized (clients) {
            if (!rooms.containsKey(room.roomId)) return;
            StringBuilder sb = new StringBuilder("USERS:");
            for (ClientHandler c : room.members) {
                if (!c.joined) continue;
                if (sb.length() > 6) sb.append(",");
                sb.append(c.nickName).append("=").append(c.isReady ? "1" : "0");
            }
            userListMsg = sb.toString();
            hostMsg = (room.host != null && room.host.joined) ? "HOST:" + room.host.nickName : null;
            snapshot = new ArrayList<>(room.members);
        }

        for (ClientHandler c : snapshot) {
            if (!c.joined) continue;
            if (hostMsg != null) sendToClient(c, hostMsg);
            sendToClient(c, userListMsg);
        }
    }

    private static String findNickById(List<ClientHandler> players, String ownerId, String fallback) {
        if (ownerId != null) {
            for (ClientHandler c : players) {
                if (ownerId.equals(c.clientId)) {
                    return c.nickName;
                }
            }
        }
        return fallback != null ? fallback : "알 수 없음";
    }

    private static void checkAndBroadcastVoteProgress(GameRoom room) {
        if (room == null) return;

        List<ClientHandler> snapshot;
        int totalVoters = 0;
        int submittedCount = 0;
        boolean allVoted = false;
        int[] counts = null;
        List<Integer> winners = null;

        synchronized (clients) {
            if (!room.votingInProgress || room.lastResultBooks.isEmpty()) {
                return;
            }

            snapshot = new ArrayList<>(room.members);
            for (ClientHandler c : snapshot) {
                if (c.joined) {
                    totalVoters++;
                    if (c.voteSubmitted) {
                        submittedCount++;
                    }
                }
            }

            if (totalVoters == 0) {
                room.votingInProgress = false;
                return;
            }

            if (submittedCount == totalVoters) {
                allVoted = true;
                room.votingInProgress = false;
                room.gameInProgress = false;

                int bookCount = room.lastResultBooks.size();
                counts = new int[bookCount];
                for (ClientHandler c : snapshot) {
                    if (c.votedBookIndex >= 0 && c.votedBookIndex < bookCount) {
                        counts[c.votedBookIndex]++;
                    }
                }

                int maxVotes = -1;
                for (int v : counts) {
                    if (v > maxVotes) maxVotes = v;
                }

                winners = new ArrayList<>();
                for (int i = 0; i < bookCount; i++) {
                    if (counts[i] == maxVotes) {
                        winners.add(i);
                    }
                }

                for (ClientHandler c : snapshot) {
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
            broadcastRoomUsers(room);
            broadcastRoomList();
        }
    }

    private static void removeClientFromCurrentRoom(ClientHandler client) {
        GameRoom affectedRoom = null;
        boolean needVoteRecheck = false;

        synchronized (clients) {
            GameRoom room = client.currentRoom;
            if (room == null) return;
            affectedRoom = room;
            client.currentRoom = null;
            client.isReady = false;
            client.readyToSwap = false;
            client.votedBookIndex = -1;
            client.voteSubmitted = false;

            room.members.remove(client);

            if (room.members.isEmpty()) {
                rooms.remove(room.roomId);
                affectedRoom = null;
            } else {
                if (room.host == client) {
                    room.host = room.members.get(0);
                    room.host.isReady = false;
                    System.out.println("[" + room.roomName + "] 방장 변경 -> " + room.host.nickName);
                }
                needVoteRecheck = room.votingInProgress;
            }
        }

        if (affectedRoom != null) {
            broadcastRoomUsers(affectedRoom);
            if (needVoteRecheck) {
                checkAndBroadcastVoteProgress(affectedRoom);
            }
        }
        broadcastRoomList();
    }

    public static class ClientHandler extends Thread {
        private Socket socket;
        private ObjectInputStream reader;
        private ObjectOutputStream writer;

        private String clientId = UUID.randomUUID().toString();
        private String nickName = "손님";
        private boolean joined = false;
        private GameRoom currentRoom = null;

        private List<byte[]> currentBookPages = new ArrayList<>();
        private List<String> currentTextContents = new ArrayList<>();
        private String currentBookOwnerId;
        private String currentOriginWord = "";
        private boolean isReady = false;
        private boolean readyToSwap = false;
        private int votedBookIndex = -1;
        private boolean voteSubmitted = false;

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
            GameRoom room = this.currentRoom;
            if (room == null) return;

            List<ClientHandler> snapshot;
            synchronized (clients) {
                if (this != room.host) {
                    sendToClient(this, "NOTIFY:방장만 수업을 시작할 수 있습니다.");
                    return;
                }
                if (room.gameInProgress || room.votingInProgress) {
                    sendToClient(this, "NOTIFY:이미 진행 중인 게임이 있습니다.");
                    return;
                }

                snapshot = new ArrayList<>(room.members);
                if (snapshot.size() < 2) {
                    sendToClient(this, "NOTIFY:시작하려면 최소 2명 이상 필요합니다.");
                    return;
                }

                for (ClientHandler c : snapshot) {
                    if (c != room.host && !c.isReady) {
                        sendToClient(this, "NOTIFY:아직 출석하지 않은 참가자가 있습니다.");
                        return;
                    }
                }

                room.gameInProgress = true;
                room.votingInProgress = false;
                room.lastResultBooks.clear();
            }

            Random rand = new Random();
            int totalPlayers = snapshot.size();
            System.out.println("[" + room.roomName + "] 게임 시작 - 총 " + totalPlayers + "명");

            for (ClientHandler c : snapshot) {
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
            broadcastRoomList();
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
                            sendToClient(this, "JOIN_OK");
                            System.out.println("[접속 성공] " + nickName);
                            sendRoomListTo(this);
                        } else if (!this.joined) {
                            // JOIN 이전 무시
                        } else if ("ROOM_LIST".equals(msgStr)) {
                            sendRoomListTo(this);
                        } else if (msgStr.startsWith("CREATE_ROOM:")) {
                            // 형식: CREATE_ROOM:최대인원:방이름
                            String rest = msgStr.substring(12);
                            int colon = rest.indexOf(':');
                            int maxCap = 6;
                            String rName = nickName + "님의 교실";
                            if (colon >= 0) {
                                try {
                                    maxCap = Math.max(2, Math.min(12, Integer.parseInt(rest.substring(0, colon).trim())));
                                } catch (NumberFormatException ignored) {}
                                String rawName = rest.substring(colon + 1).trim();
                                if (!rawName.isEmpty()) rName = rawName;
                            }

                            removeClientFromCurrentRoom(this);
                            String roomId = UUID.randomUUID().toString();
                            GameRoom newRoom = new GameRoom(roomId, rName, maxCap, this);
                            synchronized (clients) {
                                rooms.put(roomId, newRoom);
                            }
                            sendToClient(this, "ROOM_JOIN_OK:" + rName);
                            broadcastRoomUsers(newRoom);
                            broadcastRoomList();
                        } else if (msgStr.startsWith("JOIN_ROOM:")) {
                            String targetId = msgStr.substring(10).trim();
                            GameRoom targetRoom;
                            synchronized (clients) {
                                targetRoom = rooms.get(targetId);
                            }

                            if (targetRoom == null) {
                                sendToClient(this, "ROOM_FAIL:존재하지 않는 방입니다.");
                                sendRoomListTo(this);
                                continue;
                            }

                            synchronized (clients) {
                                if (targetRoom.gameInProgress || targetRoom.votingInProgress) {
                                    sendToClient(this, "ROOM_FAIL:이미 게임이 진행 중인 방입니다.");
                                    continue;
                                }
                                if (targetRoom.members.size() >= targetRoom.maxPlayers) {
                                    sendToClient(this, "ROOM_FAIL:방 인원이 가득 찼습니다.");
                                    continue;
                                }
                                if (!targetRoom.members.contains(this)) {
                                    targetRoom.members.add(this);
                                }
                                this.currentRoom = targetRoom;
                                this.isReady = false;
                            }

                            sendToClient(this, "ROOM_JOIN_OK:" + targetRoom.roomName);
                            broadcastRoomUsers(targetRoom);
                            broadcastRoomList();
                        } else if ("LEAVE_ROOM".equals(msgStr)) {
                            removeClientFromCurrentRoom(this);
                            sendRoomListTo(this);
                        } else if ("LOBBY_SYNC".equals(msgStr)) {
                            if (this.currentRoom != null) {
                                broadcastRoomUsers(this.currentRoom);
                            }
                        } else if (msgStr.startsWith("CHAT:")) {
                            GameRoom room = this.currentRoom;
                            if (room != null) {
                                String chatContent = msgStr.substring(5);
                                String broadcastChat = "CHAT:" + nickName + ":" + chatContent;
                                List<ClientHandler> targets;
                                synchronized (clients) {
                                    targets = new ArrayList<>(room.members);
                                }
                                for (ClientHandler c : targets) {
                                    sendToClient(c, broadcastChat);
                                }
                            }
                        } else if ("PLAYER_READY".equals(msgStr)) {
                            GameRoom room = this.currentRoom;
                            if (room != null) {
                                synchronized (clients) {
                                    if (this != room.host) {
                                        this.isReady = true;
                                    }
                                }
                                broadcastRoomUsers(room);
                            }
                        } else if ("PLAYER_UNREADY".equals(msgStr)) {
                            GameRoom room = this.currentRoom;
                            if (room != null) {
                                synchronized (clients) {
                                    if (this != room.host) {
                                        this.isReady = false;
                                    }
                                }
                                broadcastRoomUsers(room);
                            }
                        } else if ("START_GAME".equals(msgStr)) {
                            tryStartGame();
                        } else if (msgStr.startsWith("VOTE_SUBMIT:")) {
                            GameRoom room = this.currentRoom;
                            if (room != null) {
                                try {
                                    int chosenIdx = Integer.parseInt(msgStr.substring(12).trim());
                                    boolean accepted = false;
                                    synchronized (clients) {
                                        if (room.votingInProgress && !this.voteSubmitted
                                                && chosenIdx >= 0 && chosenIdx < room.lastResultBooks.size()) {
                                            this.votedBookIndex = chosenIdx;
                                            this.voteSubmitted = true;
                                            accepted = true;
                                        }
                                    }
                                    if (accepted) {
                                        checkAndBroadcastVoteProgress(room);
                                    }
                                } catch (NumberFormatException ignored) {
                                }
                            }
                        }

                    } else if (obj instanceof SketchMessage) {
                        if (!this.joined || this.currentRoom == null) continue;
                        GameRoom room = this.currentRoom;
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

                            List<ClientHandler> snapshot;
                            synchronized (clients) {
                                snapshot = new ArrayList<>(room.members);
                            }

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
                                        room.lastResultBooks = new ArrayList<>(books);
                                        room.votingInProgress = true;
                                        room.gameInProgress = false;
                                        for (ClientHandler c : snapshot) {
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

                                    broadcastRoomUsers(room);
                                    broadcastRoomList();
                                    checkAndBroadcastVoteProgress(room);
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
                removeClientFromCurrentRoom(this);
                synchronized (clients) {
                    clients.remove(this);
                }
                closeQuietly();
                System.out.println("[퇴장] " + nickName);
            }
        }
    }
}