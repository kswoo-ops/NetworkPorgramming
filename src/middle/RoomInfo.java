package middle;

import java.io.Serializable;

public class RoomInfo implements Serializable {
    private static final long serialVersionUID = 1L;

    private String roomId;
    private String roomName;
    private String hostName;
    private int currentCount;
    private int maxCount;
    private boolean playing;

    public RoomInfo(String roomId, String roomName, String hostName,
                    int currentCount, int maxCount, boolean playing) {
        this.roomId = roomId;
        this.roomName = roomName;
        this.hostName = hostName;
        this.currentCount = currentCount;
        this.maxCount = maxCount;
        this.playing = playing;
    }

    public String getRoomId() { return roomId; }
    public String getRoomName() { return roomName; }
    public String getHostName() { return hostName; }
    public int getCurrentCount() { return currentCount; }
    public int getMaxCount() { return maxCount; }
    public boolean isPlaying() { return playing; }
}