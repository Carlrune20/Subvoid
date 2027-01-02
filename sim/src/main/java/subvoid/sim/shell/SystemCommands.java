package subvoid.sim.shell;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import subvoid.sim.net.Address;
import subvoid.sim.net.Ip;
import subvoid.sim.net.Net;
import subvoid.sim.net.Subnet;
import subvoid.sim.shell.Shell.Io;
import subvoid.sim.shell.Shell.Task;

import static subvoid.sim.shell.Commands.need;

/** Commands for the computer itself: what runs, who uses it, its disks and its network. */
final class SystemCommands {
    /** Ticks to wait for an answer. */
    private static final int PING_TICKS = 40, SCAN_TICKS = 40, MAX_HOPS = 9, MAX_TAPPED = 64;

    private final Shell shell;
    private final Computer computer;

    SystemCommands(Shell shell) {
        this.shell = shell;
        computer = shell.computer;
    }

    /** Colors the whole screen, or some words. */
    private void color(List<String> args, Io io) throws ShellError {
        if (args.isEmpty()) {
            Ink now = computer.color();
            shell.out(io, (now == null ? "not set" : now) + "\n");
            for (String name : Ink.names()) shell.out(io, Ink.named(name).paint(name) + " ");
            shell.out(io, "off\n");
            return;
        }
        String name = args.getFirst(), file = computer.colorFile();
        Ink ink = Ink.named(name);
        if (ink == null && !name.equals("off")) throw new ShellError(name + ": no such color. Type color for a list");
        if (args.size() > 1) {
            String text = String.join(" ", args.subList(1, args.size()));
            shell.out(io, (ink == null ? Ink.plain(text) : ink.paint(text)) + "\n");
            return;
        }
        shell.administrator();
        if (ink != null) shell.write(file, ink + "\n");
        else if (shell.kind(file) != null) shell.remove(file);
        computer.recolor();
    }

    /** Lists the sessions of the computer, or shows another one on this monitor. */
    private void tty(List<String> args, Io io) throws ShellError {
        int now = shell.console == null ? 0 : shell.console.number;
        if (args.isEmpty()) {
            for (int tty = 1; tty <= computer.ttys(); tty++) {
                User user = computer.used(tty) ? computer.tty(tty).user() : null;
                shell.out(io, "tty" + tty + "  " + (tty == now ? "this one" : !computer.used(tty) ? "not used yet" : user == null ? "nobody" : user.name()) + "\n");
            }
            return;
        }
        if (now == 0) throw new ShellError("only works at a monitor of this computer");
        String number = args.getFirst().replaceFirst("^(/dev/)?tty", "");
        if (!number.matches("[1-9]") || Integer.parseInt(number) > computer.ttys()) throw new ShellError(args.getFirst() + ": there is only " + (computer.ttys() == 1 ? "tty1" : "tty1 to tty" + computer.ttys()));
        computer.show(shell.console, Integer.parseInt(number));
    }

    void run(String name, List<String> args, Io io) throws ShellError {
        switch (name) {
            case "ps" -> {
                StringBuilder out = new StringBuilder(Commands.TITLES + "\n");
                computer.shells().stream().sorted(Comparator.comparingInt((Shell s) -> s.id)).forEach(s -> out.append(Commands.line(s)).append('\n'));
                shell.out(io, out.toString());
            }
            case "top" -> shell.push(new Top(shell));
            case "jobs" -> shell.commands().print(jobs().stream().map(job -> "[" + job.id + "] " + job.title).toList(), io);
            case "fg" -> {
                Shell job = args.isEmpty() ? jobs().isEmpty() ? null : jobs().getLast() : job(args.getFirst());
                if (job == null || job.console != shell.console || job == shell) throw new ShellError("no such job");
                if (!shell.front()) throw new ShellError("only works at the keyboard");
                shell.out(io, job.title + "\n");
                job.announced = false;
                shell.console.front(job);
                until(List.of(job));
            }
            case "wait" -> {
                List<Shell> wanted = new ArrayList<>();
                for (String arg : args) {
                    Shell job = job(arg);
                    if (job != null && job != shell) wanted.add(job);
                }
                if (args.isEmpty()) wanted.addAll(jobs());
                wanted.forEach(job -> job.announced = false);
                until(wanted);
            }
            case "kill" -> {
                for (String arg : need(args, 1, "a number from ps")) {
                    Shell job = job(arg);
                    if (job == null) throw new ShellError(arg + ": nothing has that number");
                    job.announced = false;
                    shell.kill(job);
                }
            }
            case "service" -> service(args, io);
            case "log" -> {
                if (computer.simple()) throw new ShellError("this computer keeps no log");
                if (args.isEmpty()) shell.out(io, computer.log.text());
                else {
                    shell.administrator();
                    computer.log.add(String.join(" ", args));
                }
            }
            case "devices" -> {
                StringBuilder out = new StringBuilder();
                List<String> names = new ArrayList<>(computer.devices().machines());
                names.addAll(computer.devices().pins());
                for (String device : names) out.append(String.format(Locale.ROOT, "%-20s %-17s %s\n", device, computer.describeDevice(device), computer.devices().read(device).strip()));
                shell.out(io, out.isEmpty() ? "No machine is on the network\n" : out.toString());
            }
            case "dash" -> shell.push(new Dashboard(shell, !args.isEmpty() ? shell.read(shell.resolve(args.getFirst())) : shell.kind(Dashboard.FILE) == Volume.Kind.FILE ? shell.read(Dashboard.FILE) : ""));
            case "map" -> shell.push(new MapApp(shell, args));
            case "files" -> shell.push(new FileManager(shell, shell.folder, args.isEmpty() ? computer.simple() ? "" : Computer.MEDIA : shell.resolve(args.getFirst())));
            case "ping" -> ping(args.isEmpty() ? null : args.getFirst(), io);
            case "tap" -> tap(args, io);
            case "ip" -> ip(args, io);
            case "scan" -> scan(args.isEmpty() ? null : args.getFirst(), io);
            case "trace" -> trace(need(args, 1, "a name or an address").getFirst(), io);
            case "networks" -> networks(io);
            case "wifi" -> wifi(args, io);
            case "mail" -> mail(args, io);
            case "fetch" -> fetch(need(args, 1, "a computer"), io);
            case "ssh" -> {
                String[] where = need(args, 1, "a computer").getFirst().split("@", 2);
                String who = where.length == 1 ? User.OWNER.name() : where[0], host = where[where.length - 1];
                if (args.size() == 1) shell.push(new Remote(shell, who, host));
                else shell.push(new Call(shell, who, host, "run " + String.join(" ", args.subList(1, args.size())), io, null));
            }
            case "scp" -> scp(need(args, 2, "a file, and where to put it: computer:/file"), io);
            case "pkg" -> new Packages(shell).run(args, io);
            case "fsck" -> {
                boolean fix = args.contains("-f");
                String drive = args.stream().filter(a -> !a.equals("-f")).findFirst().orElse(null);
                Disk disk = drive == null ? computer.system() : disk(drive);
                if (disk == null) throw new ShellError("needs a drive");
                if (fix) shell.administrator();
                check(disk, fix, io);
            }
            case "mount" -> {
                if (args.isEmpty()) {
                    for (var entry : computer.named().entrySet()) shell.out(io, String.format(Locale.ROOT, "%-10s %s\n", entry.getKey(), entry.getValue().disk() == null ? "empty" : folder(entry.getValue().disk())));
                    return;
                }
                shell.administrator();
                if (args.size() > 1 && !args.get(1).matches(Disk.NAME)) throw new ShellError("use up to 24 letters, digits, - and _");
                computer.mount(disk(args.getFirst()), args.size() > 1 ? args.get(1) : null);
            }
            case "unmount" -> {
                shell.administrator();
                Disk disk = disk(need(args, 1, "a drive").getFirst());
                computer.mount(disk, "");
                disk.settle();
            }
            case "flash" -> Flasher.run(shell, args, io);
            case "channel" -> {
                if (args.isEmpty()) shell.out(io, (computer.channel() == 0 ? "not set" : computer.channel()) + "\n");
                else if (!args.getFirst().matches("[1-9]|1[0-6]")) throw new ShellError("use a number from 1 to 16");
                else {
                    shell.administrator();
                    shell.write(computer.channelFile(), args.getFirst() + "\n");
                }
            }
            case "color" -> color(args, io);
            case "sync" -> computer.disks().forEach(Disk::settle);
            case "df" -> df(io);
            case "label" -> {
                Disk disk = disk(need(args, 1, "a drive").getFirst());
                if (args.size() == 1) shell.out(io, disk.label() + "\n");
                else {
                    shell.administrator();
                    if (!args.get(1).matches(Disk.NAME)) throw new ShellError("use up to 24 letters, digits, - and _");
                    if (disk.locked()) throw new ShellError("the disk is write-protected");
                    if (disk.kind.once() && !disk.label().isEmpty()) throw new ShellError("it has a label already");
                    disk.label(args.get(1));
                    computer.mount();
                }
            }
            case "format" -> {
                shell.administrator();
                Disk disk = disk(need(args, 1, "a drive").getFirst());
                if (disk == computer.system()) throw new ShellError("the computer runs from it");
                shell.out(io, "Erase the " + disk.kind.title + " " + args.getFirst() + "? yes/no [no]: ");
                shell.ask(io, false, name, answer -> {
                    shell.status = answer.strip().toLowerCase(Locale.ROOT).startsWith("y") ? 0 : 1;
                    if (shell.status == 0) disk.format();
                });
            }
            case "eject" -> {
                Drive drive = computer.drive(need(args, 1, "a drive").getFirst());
                if (drive.disk() == null) throw new ShellError("it is empty");
                if (drive.eject() == null) throw new ShellError("open the computer to take it out");
                drive.disk().settle();
                drive.eject().run();
            }
            case "recover" -> shell.commands().recover(need(args, 2, "a file or folder, and where to put it"), io);
            case "install" -> {
                if (computer.simple()) throw new ShellError("only a computer with a system can do that");
                shell.administrator();
                shell.push(new Installer(shell, args.isEmpty() ? null : args.getFirst(), io));
            }
            case "passwd" -> {
                if (computer.simple()) throw new ShellError("this computer has no password");
                String who = args.isEmpty() ? shell.user.name() : args.getFirst();
                if (!who.equals(shell.user.name())) shell.administrator();
                password(who, name, io);
            }
            case "user" -> user(args, io);
            case "tty" -> tty(args, io);
            case "whoami" -> shell.out(io, shell.user.name() + "\n");
            case "logout" -> {
                if (computer.simple() || shell.console == null || !shell.waits()) throw new ShellError("only works at the prompt");
                if (shell.console.visitor() != null) shell.console.leaving = true;
                else {
                    if (!shell.user.owner()) computer.stopJobs(shell.console, shell.user);
                    shell.console.logout();
                }
            }
            case "name" -> {
                if (args.isEmpty()) shell.out(io, computer.address() + "\n");
                else if (computer.simple()) throw new ShellError("this computer cannot change its name");
                else if (!args.getFirst().matches(Disk.NAME)) throw new ShellError("use up to 24 letters, digits, - and _");
                else shell.write(Lodestar.NAME, args.getFirst() + "\n");
            }
            case "date" -> {
                String text = computer.clock();
                String[] parts = text.split("[ :]");
                if (!args.isEmpty()) text = args.getFirst().replaceFirst("^\\+", "").replace("%d", parts[1]).replace("%H", parts[2]).replace("%M", parts[3]).replace("%s", String.valueOf(computer.time() / Computer.TICKS));
                shell.out(io, text + "\n");
            }
            case "uptime" -> shell.out(io, computer.uptime() / Computer.TICKS + "\n");
            case "parts" -> shell.out(io, computer.hardware.get());
            case "reboot" -> {
                shell.administrator();
                if (!args.isEmpty()) computer.drive(args.getFirst());
                computer.restart(args.isEmpty() ? null : args.getFirst().replace("/dev/", ""));
            }
            default -> throw new ShellError("not found. Type help for a list");
        }
    }

    // What runs.

    /** What this console started in the background. */
    private List<Shell> jobs() { return computer.shells().stream().filter(s -> s != shell && s.console != null && s.console == shell.console && !s.waits()).toList(); }

    /** What a number means, or the name of a service. Null if nothing has it. */
    private Shell job(String name) {
        String plain = name.startsWith("%") ? name.substring(1) : name;
        if (computer.serving(plain)) return computer.services.get(plain);
        return computer.shells().stream().filter(s -> String.valueOf(s.id).equals(plain)).findFirst().orElse(null);
    }

    /** Waits until all of these end. */
    private void until(List<Shell> jobs) throws ShellError {
        shell.push(new Task() {
            @Override
            boolean step() {
                if (jobs.stream().anyMatch(job -> !job.idle())) {
                    shell.rest();
                    return false;
                }
                shell.status = jobs.isEmpty() ? 0 : jobs.getLast().status;
                return true;
            }
        });
    }

    private void service(List<String> args, Io io) throws ShellError {
        String what = args.isEmpty() ? "list" : args.getFirst();
        if (what.equals("list")) {
            if (shell.kind(Lodestar.SERVICES) == Volume.Kind.FOLDER) for (String file : shell.list(Lodestar.SERVICES)) {
                boolean off = file.endsWith(Lodestar.DISABLED);
                String name = off ? file.substring(0, file.length() - Lodestar.DISABLED.length()) : file;
                Shell last = computer.services.get(name);
                shell.out(io, String.format(Locale.ROOT, "%-20s %-12s %s\n", name, off ? "by hand" : "at start", computer.serving(name) ? "running" : last == null ? "stopped" : last.status == 0 ? "ended" : "failed"));
            }
            return;
        }
        shell.administrator();
        String name = need(args, 2, "a service").get(1), path = computer.service(name);
        if (path == null) throw new ShellError(name + ": no such service. They are scripts in /" + Lodestar.SERVICES);
        switch (what) {
            case "start" -> computer.serve(name);
            case "stop", "restart" -> {
                if (computer.serving(name)) computer.drop(computer.services.get(name));
                else if (what.equals("stop")) throw new ShellError(name + ": is not running");
                computer.log.add(name + ": stopped");
                if (what.equals("restart")) computer.serve(name);
            }
            case "enable", "disable" -> {
                String to = Lodestar.SERVICES + "/" + name + (what.equals("enable") ? "" : Lodestar.DISABLED);
                if (to.equals(path)) return;
                shell.write(to, shell.read(path));
                shell.remove(path);
            }
            default -> throw new ShellError("use list, start, stop, restart, enable or disable");
        }
    }

    // Who uses it.

    private void password(String who, String command, Io io) throws ShellError {
        shell.out(io, "New password, or nothing for none: ");
        shell.ask(io, true, command, line -> computer.accounts.password(who, line));
    }

    private void user(List<String> args, Io io) throws ShellError {
        if (computer.simple()) throw new ShellError("this computer has no users");
        if (args.isEmpty()) {
            shell.out(io, String.format("%-20s %s\n", User.OWNER.name(), "admin"));
            for (String[] line : computer.accounts.all()) shell.out(io, String.format("%-20s %s\n", line[0], line[1]));
            return;
        }
        shell.administrator();
        String name = need(args, 2, "a name").get(1);
        switch (args.getFirst()) {
            case "add" -> {
                computer.accounts.add(new User(name, args.size() > 2 && args.get(2).equals("admin")));
                if (computer.accounts.secret(User.OWNER.name()).isEmpty()) shell.out(io, "Anyone can still log in as admin. Set a password with passwd admin\n");
                password(name, "user", io);
            }
            case "remove" -> computer.accounts.remove(name);
            default -> throw new ShellError("use add or remove, and a name");
        }
    }

    // Other computers.

    /** @param name a computer, or null to look for all of them */
    private void ping(String name, Io io) throws ShellError {
        String address = name == null ? subvoid.api.Frame.EVERYONE : computer.devices().address(name);
        if (address.equals(computer.address()) || Ip.parse(address) != null && computer.net.own(Ip.parse(address))) throw new ShellError("that is this computer");
        reach(address);
        computer.wire.ping(address);
        shell.push(new Task() {
            private int waited;

            @Override
            boolean step() throws ShellError {
                var answers = computer.wire.answers();
                if (waited++ < PING_TICKS && (name == null || answers.isEmpty())) {
                    shell.rest();
                    return false;
                }
                for (var answer : answers.entrySet()) shell.out(io, String.format(Locale.ROOT, "%-24s %-16s %d ticks\n", answer.getKey(), answer.getValue().system(), answer.getValue().ticks()));
                if (answers.isEmpty()) shell.out(io, (name == null ? "Nobody" : name) + " does not answer\n");
                shell.status = answers.isEmpty() ? 1 : 0;
                return true;
            }
        });
    }

    /** Whether packets can go to a name or an address at all. */
    private void reach(String to) throws ShellError {
        if ((Ip.parse(to) != null || Net.far(to)) && !computer.net.router() && computer.net.address() == null) throw new ShellError("this computer has no address. Type ip");
    }

    /** Shows or changes the address. */
    private void ip(List<String> args, Io io) throws ShellError {
        Net net = computer.net;
        if (net.router()) {
            if (!args.isEmpty()) throw new ShellError("this is a router. Its subnets are in /" + Lodestar.SUBNETS);
            for (int i = 0; i < net.ports().size(); i++) {
                String port = net.ports().get(i);
                shell.out(io, String.format(Locale.ROOT, "port %-4s %-19s %s\n", port, net.address(port) == null ? "no subnet" : net.address(port), net.area(i)));
            }
            return;
        }
        if (args.isEmpty()) {
            Address address = net.address();
            shell.out(io, address == null ? net.gate() == null ? "No address. There is no router on this network, so use names\n" : "Asking " + net.gate() + " for an address\n"
                    : String.format(Locale.ROOT, "%-8s %s\n%-8s %s\n%-8s %s\n", "address", address, "network", net.area().isEmpty() ? address.subnet() : net.area() + ", " + address.subnet(), "router", net.gate() == null ? "none" : net.gate()));
            return;
        }
        shell.administrator();
        switch (args.getFirst()) {
            case "set" -> {
                Address address = Address.parse(need(args, 2, "an address, as in 10.37.1.20/24").get(1));
                if (address == null) throw new ShellError(args.get(1) + ": use an address and the length of its subnet, as in 10.37.1.20/24");
                shell.write(computer.addressFile(), address + "\n");
                net.choose(address);
            }
            case "auto" -> {
                if (shell.kind(computer.addressFile()) != null) shell.remove(computer.addressFile());
                net.choose(null);
            }
            default -> throw new ShellError("use set and an address, or auto");
        }
    }

    /** Finds the computers on a subnet. @param where a subnet, or null for its own */
    private void scan(String where, Io io) throws ShellError {
        Subnet subnet = where == null ? computer.net.address() == null ? null : computer.net.address().subnet() : Subnet.parse(where);
        if (where != null && subnet == null) throw new ShellError(where + ": use a subnet, as in 10.37.1.0/24");
        if (where == null && computer.net.router()) throw new ShellError("needs a subnet. Type ip for a list");
        String to = subnet == null ? subvoid.api.Frame.EVERYONE : subnet.everyone().toString();
        reach(to);
        computer.wire.ping(to);
        shell.push(new Task() {
            private int waited;

            @Override
            boolean step() throws ShellError {
                if (waited++ < SCAN_TICKS) {
                    shell.rest();
                    return false;
                }
                var answers = computer.wire.answers();
                List<String> found = new ArrayList<>(answers.keySet());
                found.sort(Comparator.comparingLong(name -> Ip.parse(name) == null ? 0 : Integer.toUnsignedLong(Ip.parse(name).bits())));
                for (String name : found) shell.out(io, String.format(Locale.ROOT, "%-16s %-20s %s\n", name, answers.get(name).name(), answers.get(name).system()));
                if (found.isEmpty()) shell.out(io, "Nobody answers\n");
                shell.status = found.isEmpty() ? 1 : 0;
                return true;
            }
        });
    }

    /** Shows the routers on the way, one after another. */
    private void trace(String to, Io io) throws ShellError {
        if (Ip.parse(to) == null && !Net.far(to)) throw new ShellError(to + ": use an address, or a name such as gate.offices");
        reach(to);
        computer.net.trace(to, 1);
        shell.push(new Task() {
            private int step = 1, waited;

            @Override
            boolean step() throws ShellError {
                String hop = computer.net.hops().get(step);
                if (hop == null && waited++ < PING_TICKS) {
                    if (computer.net.unknown(to)) throw new ShellError(to + ": no such computer");
                    // The first one can wait for the address of a name
                    if (step == 1 && waited % 10 == 0) computer.net.trace(to, 1);
                    shell.rest();
                    return false;
                }
                boolean there = hop != null && hop.endsWith(".");
                shell.out(io, String.format(Locale.ROOT, "%d  %s\n", step, hop == null ? "no answer" : there ? hop.substring(0, hop.length() - 1) : hop));
                shell.status = there ? 0 : 1;
                if (there || hop == null || step == MAX_HOPS) return true;
                waited = 0;
                computer.net.trace(to, ++step);
                return false;
            }
        });
    }

    /** Lists the subnets that its router can reach. */
    private void networks(Io io) throws ShellError {
        if (!computer.net.router() && computer.net.address() == null) throw new ShellError("there is no router on this network");
        computer.net.survey();
        shell.push(new Task() {
            private int waited;

            @Override
            boolean step() throws ShellError {
                if (!computer.net.router() && waited++ < SCAN_TICKS) {
                    shell.rest();
                    return false;
                }
                for (Net.Route route : computer.net.networks()) shell.out(io, String.format(Locale.ROOT, "%-19s %-20s %s\n", route.net(), route.area().equals("-") ? "" : route.area(), route.place()));
                return true;
            }
        });
    }

    private void wifi(List<String> args, Io io) throws ShellError {
        if (args.isEmpty()) {
            for (Computer.Station station : computer.stations())
                shell.out(io, String.format(Locale.ROOT, "%-24s %-5s %3d blocks  %s\n", station.name(), station.locked() ? "key" : "open", station.distance(), station.name().equals(computer.linked()) ? "connected" : ""));
            if (computer.stations().isEmpty()) shell.out(io, "No wireless network near. That needs a radio card and an access point\n");
            return;
        }
        shell.administrator();
        String file = computer.wifiFile();
        if (args.getFirst().equals("leave")) {
            if (shell.kind(file) != null) shell.remove(file);
            return;
        }
        if (!args.getFirst().equals("join")) throw new ShellError("use join and a name, or leave");
        String name = need(args, 2, "the name of a network").get(1), key = args.size() > 2 ? args.get(2) : "";
        Computer.Station station = computer.stations().stream().filter(each -> each.name().equals(name)).findFirst().orElse(null);
        if (station == null) throw new ShellError(name + ": no such network near. Type wifi for a list");
        if (station.locked() && key.isEmpty()) throw new ShellError(name + ": needs a key");
        String before = shell.kind(file) == null ? null : shell.read(file);
        shell.write(file, name + " " + key + "\n");
        shell.push(new Task() {
            private int waited;

            @Override
            boolean step() throws ShellError {
                // It takes the new one a moment to answer
                if (waited++ < 2 * SCAN_TICKS && (waited < SCAN_TICKS / 2 || !computer.linked().equals(name))) {
                    shell.rest();
                    return false;
                }
                if (computer.linked().equals(name)) {
                    shell.out(io, "Connected to " + name + "\n");
                    return true;
                }
                if (before == null) shell.remove(file);
                else shell.write(file, before);
                throw new ShellError(name + " does not let this computer in. Is the key right? A data wire goes before wireless");
            }
        });
    }

    /** Sends a letter, or lists those that came. */
    private void mail(List<String> args, Io io) throws ShellError {
        if (computer.simple()) throw new ShellError("this computer has no mail");
        if (args.isEmpty()) {
            String folder = shell.user.home() + "/" + Post.BOX;
            List<String> letters = shell.kind(folder) == Volume.Kind.FOLDER ? shell.list(folder) : List.of();
            for (String letter : letters) shell.out(io, letter + "  " + shell.read(folder + "/" + letter).lines().filter(line -> !line.isBlank()).findFirst().orElse("") + "\n");
            shell.out(io, letters.isEmpty() ? "No mail\n" : "They are in /" + folder + "\n");
            return;
        }
        String[] who = args.getFirst().split("@", 2);
        String text = args.size() > 1 ? String.join(" ", args.subList(1, args.size())) + "\n" : io.in() == null ? "" : io.in().text;
        if (text.isBlank()) throw new ShellError("needs a text, as in mail anna@gate.offices \"Meet me\"");
        if (text.length() > Visit.MAX_FILE) throw new ShellError("too long to send");
        // On its own it is a user here, or else a computer
        boolean here = who.length == 1 && computer.accounts.secret(who[0]) != null;
        String user = who.length == 1 && !here ? User.OWNER.name() : who[0], host = who[who.length - 1];
        String self = computer.host() + (computer.net.area().isEmpty() || computer.net.router() ? "" : "." + computer.net.area());
        if (here) Post.deliver(computer, user, shell.user.name(), computer.clock(), text);
        else shell.push(new Call(shell, null, host, "mail " + user + " " + shell.user.name() + "@" + self + "\n" + text, io, null));
    }

    /** Lists what another computer shares, or copies some of it. */
    private void fetch(List<String> args, Io io) throws ShellError {
        String wanted = args.size() > 1 ? args.get(1) : "";
        shell.push(new Call(shell, null, args.getFirst(), "share " + wanted, io, (name, text) -> {
            String path = shell.resolve(args.size() > 2 ? args.get(2) : ".");
            shell.write(shell.kind(path) == Volume.Kind.FOLDER ? (path.isEmpty() ? "" : path + "/") + name : path, text);
        }));
    }

    /** Shows orders that pass by on the wires, until someone stops it or there were enough. */
    private void tap(List<String> args, Io io) throws ShellError {
        if (!args.isEmpty() && !args.getFirst().matches("[1-9][0-9]{0,3}")) throw new ShellError("use a number of orders to wait for, or nothing");
        int most = args.isEmpty() ? Integer.MAX_VALUE : Integer.parseInt(args.getFirst());
        Deque<subvoid.api.Frame> heard = new ArrayDeque<>();
        java.util.function.Consumer<subvoid.api.Frame> ear = frame -> { if (heard.size() < MAX_TAPPED) heard.add(frame); };
        computer.taps.add(ear);
        if (shell.screen(io)) shell.out(io, "Listening. Ctrl+C stops it\n");
        shell.push(new Task() {
            private int shown;

            @Override
            boolean step() throws ShellError {
                for (; !heard.isEmpty() && shown < most; shown++) {
                    var frame = heard.poll();
                    shell.out(io, computer.devices().name(frame.from()) + " to " + computer.devices().name(frame.to()) + ": " + frame.body() + "\n");
                }
                if (shown >= most) return true;
                shell.rest();
                return false;
            }

            @Override void end() { computer.taps.remove(ear); }
        });
    }

    /** Copies one file to or from another computer. */
    private void scp(List<String> args, Io io) throws ShellError {
        String from = args.get(0), to = args.get(1);
        boolean out = to.contains(":");
        if (out == from.contains(":")) throw new ShellError("one of them has to be on another computer, as in lab:/home/notes");
        String[] far = (out ? to : from).split(":", 2), where = far[0].split("@", 2);
        String who = where.length == 1 ? User.OWNER.name() : where[0], host = where[where.length - 1];
        if (out) {
            String path = shell.resolve(from), text = shell.read(path);
            if (text.length() > Visit.MAX_FILE) throw new ShellError(from + ": too long to send");
            shell.push(new Call(shell, who, host, "put " + path.substring(path.lastIndexOf('/') + 1) + "\n" + far[1] + "\n" + text, io, null));
        } else shell.push(new Call(shell, who, host, "get " + far[1], io, (name, text) -> {
            String path = shell.resolve(to);
            shell.write(shell.kind(path) == Volume.Kind.FOLDER ? (path.isEmpty() ? "" : path + "/") + name : path, text);
        }));
    }

    // Disks.

    /** Where a disk is in the file tree, or nothing. */
    private String folder(Disk disk) {
        return disk == computer.system() ? "/" : computer.mounted().entrySet().stream().filter(e -> e.getValue() == disk).map(e -> "/" + Computer.MEDIA + "/" + e.getKey()).findFirst().orElse("");
    }

    /** Looks for damaged files, one after another. @param fix whether to replace those of the system from an install disk */
    private void check(Disk disk, boolean fix, Io io) throws ShellError {
        Volume files = disk.volume();
        boolean system = files.kind(Lodestar.FILE) != null && files.kind("bin") == Volume.Kind.FOLDER;
        Disk source = computer.disks().stream().filter(d -> d != disk && Lodestar.installer(d)).findFirst().orElse(null);
        if (fix && source == null) throw new ShellError("put in an install disk to repair from");
        Deque<String> paths = new ArrayDeque<>();
        disk.contents().forEach((path, text) -> { if (text != null) paths.add(path); });
        if (system) for (String program : Lodestar.PROGRAMS) if (files.kind("bin/" + program) == null) paths.add("bin/" + program);
        int count = paths.size();
        shell.push(new Task() {
            private int bad, fixed;

            @Override
            boolean step() throws ShellError {
                if (paths.isEmpty()) {
                    shell.out(io, count + " files, " + bad + " damaged" + (fixed > 0 ? ", " + fixed + " repaired" : "") + "\n");
                    shell.status = bad > fixed ? 1 : 0;
                    return true;
                }
                String path = paths.poll(), trouble = null, right = system ? Lodestar.original(path, disk) : null;
                try {
                    if (files.kind(path) == null) trouble = "missing";
                    else {
                        String text = files.read(path);
                        computer.spendLetters(text.length());
                        shell.pause(files.delay(text.length()));
                        if (text.indexOf(Disk.LOST) >= 0 || path.equals(Lodestar.FILE) && !text.equals(right)) trouble = "damaged";
                    }
                } catch (ShellError e) {
                    trouble = "scratched";
                }
                if (trouble == null) return false;
                bad++;
                if (fix && right != null && source.volume().kind(path) == Volume.Kind.FILE) {
                    files.write(path, right);
                    fixed++;
                    trouble = "repaired";
                }
                shell.out(io, String.format("%-10s %s\n", trouble, path));
                return false;
            }
        });
    }

    private Disk disk(String drive) throws ShellError {
        Disk disk = computer.drive(drive).disk();
        if (disk == null) throw new ShellError(drive + ": is empty");
        return disk;
    }

    private void df(Io io) throws ShellError {
        String row = "%-22s %6d of %6d B %s\n";
        if (computer.simple()) shell.out(io, String.format(Locale.ROOT, row, "/", computer.ownUsed(), computer.ownSize(), ""));
        for (var entry : computer.named().entrySet()) {
            Disk disk = entry.getValue().disk();
            shell.out(io, disk == null ? String.format(Locale.ROOT, "%-22s %-18s%s\n", "", "empty", entry.getKey()) : String.format(Locale.ROOT, row, folder(disk), disk.used(), disk.kind.capacity, entry.getKey()));
        }
    }
}
