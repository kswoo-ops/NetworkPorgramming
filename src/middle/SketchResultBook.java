package middle;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class SketchResultBook implements Serializable {
    private static final long serialVersionUID = 1L;

    private String ownerId;
    private String ownerName;
    private String secretWord;
    private List<byte[]> pagesData;
    private List<String> textContents;

    public SketchResultBook(String ownerId, String ownerName, String secretWord,
                            List<byte[]> pagesData, List<String> textContents) {
        this.ownerId = ownerId;
        this.ownerName = ownerName;
        this.secretWord = secretWord;
        this.pagesData = pagesData != null ? new ArrayList<>(pagesData) : new ArrayList<>();
        this.textContents = textContents != null ? new ArrayList<>(textContents) : new ArrayList<>();
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public String getSecretWord() {
        return secretWord;
    }

    public List<byte[]> getPagesData() {
        return pagesData;
    }

    public List<String> getTextContents() {
        return textContents;
    }
}