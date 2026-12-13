package middle;

import java.io.*;
import java.net.*;
import java.util.*;

public class ServerEx {
    private static final int PORT = 5000;
    private static final List<ClientHandler> clients = new ArrayList<>();


    private static ClientHandler host = null;
    private static volatile boolean gameInProgress = false;
    private static boolean votingInProgress = false;
    private static List<SketchResultBook> lastResultBooks = new ArrayList<>();
    private static List<ClientHandler> roster = new ArrayList<>();
    private static int round;
    private static long deadline;
    private static final java.util.Timer timer = new java.util.Timer(true);
    private static long generation;
    private static void scheduleDeadline() {
        final long token = ++generation;
        timer.schedule(new TimerTask(){ public void run(){ synchronized(clients){
            if (!gameInProgress || token != generation) return;
            for (ClientHandler c : roster) if (!c.readyToSwap) {
                c.currentBookPages.add(blankPage()); c.currentTextContents.add(""); c.readyToSwap=true;
            }
            advance();
        }}}, 121000);
    }
    private static byte[] blankPage(){
        try { java.awt.image.BufferedImage img=new java.awt.image.BufferedImage(850,480,java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g=img.createGraphics(); g.setColor(java.awt.Color.WHITE); g.fillRect(0,0,850,480); g.dispose();
            ByteArrayOutputStream b=new ByteArrayOutputStream(); javax.imageio.ImageIO.write(img,"png",b); return b.toByteArray();
        } catch(IOException e){return new byte[0];}
    }
    private static void advance(){
        for(ClientHandler c:roster) if(!c.readyToSwap) return;
        int n=roster.size();
        if(n==0)return;
        List<List<byte[]>> pages=new ArrayList<>(); List<List<String>> texts=new ArrayList<>(); List<String> owners=new ArrayList<>();
        for(ClientHandler c:roster){pages.add(c.currentBookPages);texts.add(c.currentTextContents);owners.add(c.currentBookOwnerId);}
        round++; boolean done=round>=n; deadline=System.currentTimeMillis()+120000;
        for(int i=0;i<n;i++){
            ClientHandler c=roster.get(i); int from=(i+n-1)%n;
            c.currentBookPages=pages.get(from); c.currentTextContents=texts.get(from); c.currentBookOwnerId=owners.get(from); c.readyToSwap=false;
            SketchMessage m=new SketchMessage("RECEIVE_BOOK",c.currentBookPages,round,c.currentBookOwnerId);
            m.setTextContents(c.currentTextContents);m.setCompleted(done);m.setDeadline(deadline);m.setTotalRounds(n);sendToClient(c,m);
        }
        if(!done){scheduleDeadline();return;}
        ++generation;
        playbackWaiting = true;
        for (ClientHandler c : roster) {
            SketchMessage ready = new SketchMessage("HISTORY_READY", null);
            ready.setCompleted(c == host);
            sendToClient(c, ready);
        }
    }

    private static boolean playbackWaiting;
    private static void startHistory(ClientHandler requester) {
        synchronized (clients) {
            if (!gameInProgress || !playbackWaiting || requester != host) return;
            playbackWaiting = false;
            final long token = ++generation;
            List<ClientHandler> audience = new ArrayList<>(roster);
            int n = audience.size();
            lastResultBooks = new ArrayList<>();
            for (int bi = 0; bi < n; bi++) {
                ClientHandler c = audience.get(bi);
                String word = c.currentTextContents.isEmpty() ? "" : c.currentTextContents.get(0);
                List<String> authors = new ArrayList<>();
                for (int pi = 0; pi < c.currentBookPages.size(); pi++) authors.add(audience.get((bi + pi) % n).nickName);
                lastResultBooks.add(new SketchResultBook(c.currentBookOwnerId,
                    findNickById(audience,c.currentBookOwnerId,c.nickName), word,
                    c.currentBookPages,c.currentTextContents,authors));
                c.isReady=false; c.voteSubmitted=false; c.votedBooks=new ArrayList<>();
            }
            timer.schedule(new TimerTask() {
                int b=0,p=0;
                public void run() { synchronized(clients) {
                    if (!gameInProgress || token != generation || !roster.equals(audience)) {cancel();return;}
                    if (b>=n) {
                        votingInProgress=true;
                        SketchMessage results=new SketchMessage("GAME_RESULTS",null);
                        results.setResultBooks(lastResultBooks); results.setCompleted(true);
                        for(ClientHandler c:audience) sendToClient(c,results);
                        cancel(); checkAndBroadcastVoteProgress(); return;
                    }
                    SketchResultBook book=lastResultBooks.get(b);
                    SketchMessage m=new SketchMessage("SHOW_SLIDE",book.getPagesData().get(p));
                    m.setOwnerId(book.getOwnerId()); m.setOwnerName(book.getOwnerName());
                    m.setAuthorName(audience.get((b+p)%n).nickName);
                    m.setSecretWord(book.getTextContents().get(p));
                    m.setSlideInfo(b,p,n); m.setTotalRounds(n);
                    for(ClientHandler c:audience) sendToClient(c,m);
                    if(++p>=book.getPagesData().size()){p=0;b++;}
                }}
            }, 0, 2500);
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
        synchronized(clients) {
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
                votingInProgress = false; gameInProgress=false; roster=new ArrayList<>();
                return;
            }

            if (submittedCount == totalVoters) {
                allVoted = true;
                votingInProgress = false;
                gameInProgress = false;
                roster=new ArrayList<>();

                int bookCount = lastResultBooks.size();
                counts = new int[bookCount];
                for (ClientHandler c : snapshot) {
                    for (int vb : c.votedBooks) {
                        if (vb >= 0 && vb < bookCount) {
                            counts[vb]++;
                        }
                    }
                }

                int maxVotes = 0;
                for (int v : counts) {
                    if (v > maxVotes) {
                        maxVotes = v;
                    }
                }

                winners = new ArrayList<>();
                for (int i = 0; i < bookCount; i++) {
                    if (maxVotes > 0 && counts[i] == maxVotes) {
                        winners.add(i);
                    }
                }

                for (ClientHandler c : clients) {
                    c.isReady = false;
                    c.readyToSwap = false;
                    c.votedBooks = new ArrayList<>();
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
        private List<Integer> votedBooks=new ArrayList<>();
        private boolean voteSubmitted=false;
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
                if (gameInProgress) return;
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
                votingInProgress=false; playbackWaiting=false; lastResultBooks.clear();
                roster = new ArrayList<>(snapshot); round=0; deadline=System.currentTimeMillis()+120000;
            


            int totalPlayers = snapshot.size();
            System.out.println("[게임 시작] 총 " + totalPlayers + "명 참여 (방장: " + nickName + ")");

            for (int i = 0; i < totalPlayers; i++) {
                ClientHandler c = snapshot.get(i);


                c.currentBookOwnerId = c.clientId;
                c.currentBookPages = new ArrayList<>();
                c.currentTextContents = new ArrayList<>();
                c.readyToSwap = false;

                SketchMessage startMsg = new SketchMessage(
                        "GAME_START", c.currentBookPages, 0, c.currentBookOwnerId);
                startMsg.setDeadline(deadline); startMsg.setTotalRounds(totalPlayers);
                sendToClient(c, startMsg);
            }
            scheduleDeadline();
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
                            if (gameInProgress) { sendToClient(this,"JOIN_FAIL:게임 진행 중입니다."); continue; }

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
                        else if ("LOBBY_SYNC".equals(msgStr)) { sendLobbyStateTo(this); }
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
                        else if ("PLAY_HISTORY".equals(msgStr)) {
                            startHistory(this);
                        } else if (msgStr.startsWith("VOTE_SUBMIT:")) {
                            try {
                                List<Integer> chosen = new ArrayList<>();
                                for (String part : msgStr.substring(12).split(",")) {
                                    if (part.trim().isEmpty()) continue;
                                    int v = Integer.parseInt(part.trim());
                                    if (!chosen.contains(v)) chosen.add(v);
                                }
                                boolean accepted = false;
                                synchronized (clients) {
                                    boolean valid = true;
                                    for (int v : chosen) {
                                        if (v < 0 || v >= lastResultBooks.size()) valid = false;
                                    }
                                    if (votingInProgress && !this.voteSubmitted && valid) {
                                        this.votedBooks = chosen;
                                        this.voteSubmitted = true;
                                        accepted = true;
                                    }
                                }
                                if (accepted) {
                                    System.out.println("[투표 완료] " + nickName + " -> " + chosen);
                                    ServerEx.checkAndBroadcastVoteProgress();
                                }
                            } catch (NumberFormatException ignored) {
                            }
                        }


                    } else if (obj instanceof SketchMessage) {
                        if (!this.joined) continue;
                        SketchMessage msg = (SketchMessage) obj;

                        if ("PASS_PAGE".equals(msg.getType())) {
                            synchronized(clients) {
                                if(!gameInProgress || !roster.contains(this) || round>=roster.size() || readyToSwap || msg.getPageIndex()!=round || !Objects.equals(msg.getOwnerId(),currentBookOwnerId)) continue;
                                List<byte[]> incoming=msg.getAllPagesData(); List<String> texts=msg.getTextContents();
                                if(incoming==null || incoming.size()!=round+1 || texts==null || texts.size()!=round+1) continue;
                                currentBookPages.add(incoming.get(round)); currentTextContents.add(texts.get(round)); readyToSwap=true;
                                advance();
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
                    needVoteRecheck = votingInProgress;
                    if(gameInProgress && !votingInProgress && roster.contains(this)){
                        ++generation; gameInProgress=false;
                        for(ClientHandler c:roster) if(c!=this){sendToClient(c,new SketchMessage("GAME_ABORT",null)); c.isReady=false;}
                        roster=new ArrayList<>();
                    }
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
                if (needVoteRecheck) checkAndBroadcastVoteProgress();
                if (needBroadcast) {
                    System.out.println("[퇴장] " + nickName);
                    ServerEx.broadcastUserList();
                }
            }
        }
    }
}