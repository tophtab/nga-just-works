package fixture;
import java.util.ArrayList;
import java.util.List;
public final class TimingLogs {
    public static final List<String> messages = new ArrayList<>();
    public static boolean contains(String text) { return messages.stream().anyMatch(message -> message.contains(text)); }
    public static long count(String text) { return messages.stream().filter(message -> message.contains(text)).count(); }
}