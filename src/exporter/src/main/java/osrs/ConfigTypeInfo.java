package osrs;
import net.runelite.cache.ConfigType;
public class ConfigTypeInfo {
    public static void main(String[] args) {
        for (ConfigType type : ConfigType.values()) {
            System.out.println(type.name() + ": " + type.getId());
        }
    }
}
