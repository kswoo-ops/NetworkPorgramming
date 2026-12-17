package middle;
import java.io.*;
import java.net.*;
import java.util.*;

public class ServerEx {
    private static final int PORT=5000;
    private static final Object LOCK=new Object();
    private static final List<ClientHandler> connections=new ArrayList<>();
    private static final Map<String,Room> rooms=new LinkedHashMap<>();
    private static final java.util.Timer timer=new java.util.Timer(true);
    private static class Room {
        final String id=UUID.randomUUID().toString();
        final String name; final int max;
        final List<ClientHandler> clients=new ArrayList<>();
        final Set<ClientHandler> pendingReturn=new HashSet<>();
        Room(String name,int max){this.name=name;this.max=max;}
        boolean busy(){return gameInProgress || !pendingReturn.isEmpty();}
    private ClientHandler host = null;
    private volatile boolean gameInProgress = false;
    private boolean votingInProgress = false;
    private List<SketchResultBook> lastResultBooks = new ArrayList<>();
    private List<ClientHandler> roster = new ArrayList<>();
    private int round;
    private long deadline;

    private long generation;
    // 제한시간 처리, 제출 안 한 사람은 빈 페이지로 넘김
    private void scheduleDeadline() {
        final long token = ++generation;
        timer.schedule(new TimerTask(){ public void run(){ synchronized(LOCK){
            if (!gameInProgress || token != generation) return;
            for (ClientHandler c : roster) if (!c.readyToSwap) {
                c.currentBookPages.add(blankPage()); c.currentTextContents.add(""); c.readyToSwap=true;
            }
            advance();
        }}}, 121000);
    }
    // 시간초과 때 사용할 빈 그림
    private byte[] blankPage(){
        try { java.awt.image.BufferedImage img=new java.awt.image.BufferedImage(850,480,java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g=img.createGraphics(); g.setColor(java.awt.Color.WHITE); g.fillRect(0,0,850,480); g.dispose();
            ByteArrayOutputStream b=new ByteArrayOutputStream(); javax.imageio.ImageIO.write(img,"png",b); return b.toByteArray();
        } catch(IOException e){return new byte[0];}
    }
    // 전원 제출하면 스케치북 하나씩 돌리기
    private void advance(){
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

    private boolean playbackWaiting;
    private boolean nextHistoryWaiting;
    private int historyBookIndex;
    // 방장이 재생 버튼 눌렀을 때
    private void startHistory(ClientHandler requester) {
        synchronized (LOCK) {
            if (!gameInProgress || !playbackWaiting || requester != host) return;
            playbackWaiting = false;
            nextHistoryWaiting = false;
            historyBookIndex = 0;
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
            playHistoryBook();
        }
    }

    // 한 권씩 재생하고 방장이 다음 주제 누를 때까지 대기
    private void playHistoryBook() {
        final long token = ++generation;
        final int b = historyBookIndex;
        final List<ClientHandler> audience = new ArrayList<>(roster);
        final int n = audience.size();
        final SketchResultBook book = lastResultBooks.get(b);
        timer.schedule(new TimerTask() {
            int p = 0;
            public void run() { synchronized (LOCK) {
                if (!gameInProgress || token != generation || !roster.equals(audience)) {
                    cancel(); return;
                }
                if (p >= book.getPagesData().size()) {
                    cancel();
                    if (b + 1 >= lastResultBooks.size()) {
                        votingInProgress = true;
                        SketchMessage results = new SketchMessage("GAME_RESULTS", null);
                        results.setResultBooks(lastResultBooks);
                        results.setCompleted(true);
                        for (ClientHandler c : audience) sendToClient(c, results);
                        checkAndBroadcastVoteProgress();
                    } else {
                        nextHistoryWaiting = true;
                        for (ClientHandler c : audience) {
                            SketchMessage wait = new SketchMessage("HISTORY_BOOK_END", null);
                            wait.setSlideInfo(b, p - 1, n);
                            wait.setCompleted(c == host);
                            sendToClient(c, wait);
                        }
                    }
                    return;
                }
                SketchMessage m = new SketchMessage("SHOW_SLIDE", book.getPagesData().get(p));
                m.setOwnerId(book.getOwnerId()); m.setOwnerName(book.getOwnerName());
                m.setAuthorName(audience.get((b+p)%n).nickName);
                m.setSecretWord(book.getTextContents().get(p));
                m.setSlideInfo(b,p,n); m.setTotalRounds(n);
                for (ClientHandler c : audience) sendToClient(c,m);
                p++;
            }}
        }, 0, 2500);
    }

    // 방장 요청이 맞는지 확인하고 다음 책 재생
    private void nextHistory(ClientHandler requester, int finishedBook) {
        synchronized (LOCK) {
            if (!gameInProgress || !nextHistoryWaiting || requester != host
                    || finishedBook != historyBookIndex || historyBookIndex + 1 >= lastResultBooks.size()) return;
            nextHistoryWaiting = false;
            historyBookIndex++;
            playHistoryBook();
        }
    }

    // 대기실 사람 목록 문자열로 만들기
    private String userListMessage() {
        StringJoiner users = new StringJoiner(",", "USERS:", "");
        for (ClientHandler c : clients) {
            if (c.joined) users.add(c.nickName + "=" + (c.isReady ? "1" : "0"));
        }
        return users.toString();
    }

    private String hostMessage() {
        return host != null && host.joined ? "HOST:" + host.nickName : null;
    }

    private void sendLobbyMessages(ClientHandler target, String hostMsg, String userListMsg) {
        if (target == null || !target.joined) return;
        if (hostMsg != null) sendToClient(target, hostMsg);
        sendToClient(target, userListMsg);
    }

    // 로비 돌아온 사람한테 현재 상태 다시 전송
    private void sendLobbyStateTo(ClientHandler target) {
        String users, host;
        synchronized (LOCK) {
            users = userListMessage();
            host = hostMessage();
        }
        sendLobbyMessages(target, host, users);
    }

    // 방에 있는 사람들한테 목록 갱신
    public void broadcastUserList() {
        List<ClientHandler> snapshot;
        String users, host;
        synchronized (LOCK) {
            users = userListMessage();
            host = hostMessage();
            snapshot = new ArrayList<>(clients);
        }
        for (ClientHandler c : snapshot) sendLobbyMessages(c, host, users);
    }

    private String findNickById(List<ClientHandler> players, String ownerId, String fallbackWord) {
        if (ownerId != null) {
            for (ClientHandler c : players) {
                if (ownerId.equals(c.clientId)) {
                    return c.nickName;
                }
            }
        }
        return fallbackWord != null ? fallbackWord : "알 수 없음";
    }

    // 전원 투표했는지 검사하고 1등 계산
    private void checkAndBroadcastVoteProgress() {
        synchronized (LOCK) {
            if (!votingInProgress || lastResultBooks.isEmpty()) return;

            List<ClientHandler> snapshot = new ArrayList<>();
            int submittedCount = 0;
            for (ClientHandler c : clients) {
                if (!c.joined) continue;
                snapshot.add(c);
                if (c.voteSubmitted) submittedCount++;
            }

            int totalVoters = snapshot.size();
            if (totalVoters == 0) {
                votingInProgress = false;
                gameInProgress = false;
                roster = new ArrayList<>();
                return;
            }

            boolean allVoted = submittedCount == totalVoters;
            int[] counts = new int[lastResultBooks.size()];
            List<Integer> winners = new ArrayList<>();
            if (allVoted) {
                votingInProgress = false;
                gameInProgress = false;
                roster = new ArrayList<>();
                for (ClientHandler c : snapshot) {
                    for (int vote : c.votedBooks) {
                        if (vote >= 0 && vote < counts.length) counts[vote]++;
                    }
                }
                int maxVotes = Arrays.stream(counts).max().orElse(0);
                for (int i = 0; i < counts.length; i++) {
                    if (maxVotes > 0 && counts[i] == maxVotes) winners.add(i);
                }
                for (ClientHandler c : clients) {
                    c.isReady = false;
                    c.readyToSwap = false;
                    c.votedBooks = new ArrayList<>();
                    c.voteSubmitted = false;
                }
            }

            String status = "VOTE_STATUS:" + submittedCount + "," + totalVoters;
            for (ClientHandler c : snapshot) sendToClient(c, status);
            if (!allVoted) return;

            SketchMessage result = new SketchMessage("VOTE_RESULT", null);
            result.setWinnerIndices(winners);
            result.setVoteCounts(counts);
            pendingReturn.addAll(snapshot);
            for (ClientHandler c : snapshot) sendToClient(c, result);
            broadcastUserList();
            broadcastRooms();
            System.out.println("[투표 종료] 1등 인덱스: " + winners + ", 득표수: " + Arrays.toString(counts));
        }
    }

        // 방장인지, 인원수랑 준비 상태 확인
        private void tryStartGame(ClientHandler requester) {
            List<ClientHandler> snapshot;
            synchronized (LOCK) {
                if (busy()) {sendToClient(requester,"NOTIFY:이전 게임이 끝날 때까지 기다려 주세요."); return;}
                if (requester != host) {
                    sendToClient(requester, "NOTIFY:방장만 게임을 시작할 수 있습니다.");
                    return;
                }

                snapshot = new ArrayList<>();
                for (ClientHandler c : clients) {
                    if (c.joined) {
                        snapshot.add(c);
                    }
                }

                if (snapshot.size() < 2) {
                    sendToClient(requester, "NOTIFY:게임을 시작하려면 최소 2명 이상 필요합니다.");
                    return;
                }

                for (ClientHandler c : snapshot) {
                    if (c != host && !c.isReady) {
                        sendToClient(requester, "NOTIFY:아직 준비하지 않은 참가자가 있습니다.");
                        return;
                    }
                }

                gameInProgress = true;
                broadcastRooms();
                votingInProgress=false; playbackWaiting=false; nextHistoryWaiting=false; lastResultBooks.clear();
                roster = new ArrayList<>(snapshot); round=0; deadline=System.currentTimeMillis()+120000;
            

            int totalPlayers = snapshot.size();
            System.out.println("[게임 시작] 총 " + totalPlayers + "명 참여 (방장: " + requester.nickName + ")");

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

    }
    public static void main(String[] args) {
        System.out.println("텔레스트레이션 릴레이 서버 시작... (포트: " + PORT + ")");
        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            while (true) {
                Socket socket = serverSocket.accept();
                ClientHandler handler = new ClientHandler(socket);
                synchronized (LOCK) {
                    connections.add(handler);
                }
                handler.start();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // 클라이언트 한 명한테 메시지 보내기
    private static void sendToClient(ClientHandler c, Object obj) {
        if (c == null || c.writer == null || obj == null) {
            return;
        }
        synchronized (c.writer) {
            try {
                NetworkUtils.send(c.writer, obj);
            } catch (IOException e) {
                System.out.println("[전송 실패] " + c.nickName + " : " + e.getMessage());
                c.closeQuietly();
            }
        }
    }

    public static class ClientHandler extends Thread {
        private Socket socket;
        private Room room;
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

        @Override public void run() {
            try {
                writer=new ObjectOutputStream(socket.getOutputStream()); writer.flush(); writer.reset();
                reader=new ObjectInputStream(socket.getInputStream());
                Object obj;
                while((obj=reader.readObject())!=null) {
                    synchronized(LOCK) {
                        if(obj instanceof String) handle((String)obj);
                        else if(obj instanceof SketchMessage && room!=null) {
                            SketchMessage msg=(SketchMessage)obj; Room r=room;
                            if(!"PASS_PAGE".equals(msg.getType()) || !r.gameInProgress || !r.roster.contains(this)
                               || r.round>=r.roster.size() || readyToSwap || msg.getPageIndex()!=r.round
                               || !Objects.equals(msg.getOwnerId(),currentBookOwnerId)) continue;
                            List<byte[]> incoming=msg.getAllPagesData(); List<String> texts=msg.getTextContents();
                            if(incoming==null || incoming.size()!=r.round+1 || texts==null || texts.size()!=r.round+1) continue;
                            currentBookPages.add(incoming.get(r.round)); currentTextContents.add(texts.get(r.round)); readyToSwap=true;
                            r.advance();
                        }
                    }
                }
            } catch(EOFException ignored) {} catch(Exception e){e.printStackTrace();}
            finally { synchronized(LOCK){connections.remove(this); leave(this); broadcastRooms();} closeQuietly(); }
        }
        // 클라이언트에서 온 문자열 명령 처리
        private void handle(String m) {
            if(!joined) {
                if(!m.startsWith("JOIN:")) return;
                String nick=m.substring(5).trim();
                if(nick.isEmpty() || nick.contains(":") || nick.contains(",")) {sendToClient(this,"JOIN_FAIL:사용할 수 없는 닉네임입니다.");return;}
                for(ClientHandler c:connections) if(c.joined && c.nickName.equals(nick)){sendToClient(this,"JOIN_FAIL:이미 사용 중인 닉네임입니다.");return;}
                nickName=nick; joined=true; sendToClient(this,"JOIN_OK"); return;
            }
            if(room==null) {
                if(m.equals("ROOM_LIST")) sendRooms(this);
                else if(m.startsWith("CREATE_ROOM:")) {
                    String[] p=m.split(":",3);
                    try {int max=Integer.parseInt(p[1]); String name=p[2].trim();
                        if(max<2 || max>12 || name.isEmpty()) throw new IllegalArgumentException();
                        Room r=new Room(name,max); rooms.put(r.id,r); enter(this,r);
                    }catch(RuntimeException e){sendToClient(this,"ROOM_FAIL:방 이름 또는 인원을 확인하세요.");}
                } else if(m.startsWith("JOIN_ROOM:")) {
                    Room r=rooms.get(m.substring(10));
                    if(r==null || r.busy() || r.clients.size()>=r.max) sendToClient(this,"ROOM_FAIL:입장할 수 없는 방입니다.");
                    else enter(this,r);
                }
                return;
            }
            Room r=room;
            if(m.equals("LOBBY_SYNC")) {r.pendingReturn.remove(this); r.sendLobbyStateTo(this); broadcastRooms();}
            else if(m.equals("LEAVE_ROOM")) {
                if(r.gameInProgress) sendToClient(this,"NOTIFY:게임 진행 중에는 나갈 수 없습니다.");
                else {leave(this); sendToClient(this,"ROOM_LEFT"); broadcastRooms();}
            } else if(m.startsWith("CHAT:")) {for(ClientHandler c:r.clients) sendToClient(c,"CHAT:"+nickName+":"+m.substring(5));}
            else if(m.equals("PLAYER_READY") || m.equals("PLAYER_UNREADY")) {
                if(!r.gameInProgress && this!=r.host) {isReady=m.equals("PLAYER_READY");r.broadcastUserList();}
            } else if(m.equals("START_GAME")) r.tryStartGame(this);
            else if(m.equals("PLAY_HISTORY")) r.startHistory(this);
            else if(m.startsWith("NEXT_HISTORY:")) {try{r.nextHistory(this,Integer.parseInt(m.substring(13)));}catch(NumberFormatException ignored){}}
            else if(m.startsWith("VOTE_SUBMIT:") && r.votingInProgress && !voteSubmitted) {
                try { List<Integer> chosen=new ArrayList<>();
                    for(String part:m.substring(12).split(",")){if(part.trim().isEmpty())continue; int v=Integer.parseInt(part.trim()); if(v<0 || v>=r.lastResultBooks.size())return; if(!chosen.contains(v))chosen.add(v);}
                    votedBooks=chosen;voteSubmitted=true;r.checkAndBroadcastVoteProgress();
                } catch(NumberFormatException ignored){}
            }
        }
    }
    // 방 목록 요청하면 현재 방들 보내줌
    private static void sendRooms(ClientHandler c){
        List<RoomInfo> list=new ArrayList<>();
        for(Room r:rooms.values()) list.add(new RoomInfo(r.id,r.name,r.host.nickName,r.clients.size(),r.max,r.busy()));
        SketchMessage m=new SketchMessage("ROOM_LIST",null);m.setRoomList(list);sendToClient(c,m);
    }
    private static void broadcastRooms(){for(ClientHandler c:connections)if(c.joined && c.room==null)sendRooms(c);}
    // 입장했을 때 방 정보 갱신
    private static void enter(ClientHandler c,Room r){
        c.room=r;c.isReady=false;r.clients.add(c);if(r.host==null)r.host=c;
        sendToClient(c,"ROOM_JOIN_OK:"+r.name);r.broadcastUserList();broadcastRooms();
    }
    // 방에서 나갔을 때 처리
    private static void leave(ClientHandler c){
        Room r=c.room;if(r==null)return;
        c.room=null;c.isReady=false;r.clients.remove(c);r.pendingReturn.remove(c);
        if(r.gameInProgress && !r.votingInProgress){
            ++r.generation;r.gameInProgress=false;r.playbackWaiting=false;r.nextHistoryWaiting=false;
            for(ClientHandler other:r.roster)if(other!=c){other.isReady=false;r.pendingReturn.add(other);sendToClient(other,new SketchMessage("GAME_ABORT",null));}
            r.roster.clear();
        }
        if(r.host==c){r.host=r.clients.isEmpty()?null:r.clients.get(0);if(r.host!=null)r.host.isReady=false;}
        if(r.clients.isEmpty()){++r.generation;rooms.remove(r.id);return;}
        if(r.votingInProgress)r.checkAndBroadcastVoteProgress();
        r.broadcastUserList();
    }
}
