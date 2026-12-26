package subvoid.sim.net;

/** The address of a computer, and the subnet it is in. */
public record Address(Ip ip, Subnet subnet) {
    /** What a text such as 10.37.1.20/24 says, or null if no computer can have that. */
    public static Address parse(String text) {
        Subnet subnet = Subnet.parse(text);
        Ip ip = Ip.parse(text.split("/", 2)[0]);
        return subnet == null || !subnet.usable(ip) ? null : new Address(ip, subnet);
    }

    @Override public String toString() { return ip + "/" + subnet.length(); }
}
