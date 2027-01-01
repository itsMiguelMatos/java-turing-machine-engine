package turing;

import java.io.InputStream;
import java.io.PrintStream;
import java.util.Scanner;

final class ConsoleLab {
    private ConsoleLab() {}
    static void run(InputStream in, PrintStream out, PrintStream err) {
        var scanner = new Scanner(in);
        while (true) {
            out.println("\nTURING ENGINE | Experiments");
            int i = 1;
            for (var e : LabSession.EXAMPLES) out.println((i++) + ". " + e.label());
            out.println(i + ". Stored-program comparison");
            out.println("0. Exit"); out.print("> "); out.flush();
            if (!scanner.hasNextLine()) return;
            String selection = scanner.nextLine().strip();
            if (selection.equals("0")) return;
            int n;
            try { n = Integer.parseInt(selection); }
            catch (NumberFormatException e) { out.println("Enter a menu number."); continue; }
            if (n < 1 || n > i) { out.println("Invalid experiment."); continue; }
            boolean compare = n == i;
            var e = LabSession.EXAMPLES.get(compare ? 0 : n - 1);
            out.print("Input [default: " + e.input() + "] > "); out.flush();
            if (!scanner.hasNextLine()) return;
            String input = scanner.nextLine();
            if (input.isEmpty()) input = e.input();
            if (input.length() > LabSession.MAX_INPUT) { out.println("Input limited to 256 symbols."); continue; }
            if (compare) Main.execute(new String[]{"compare-increment", e.path().toString(), input, "100"}, out, err);
            else Main.execute(new String[]{e.path().toString(), input, "100",
                    e.file().equals("branching") || e.file().equals("convergence") || e.file().equals("loop")
                            ? "search" : "trace"}, out, err);
        }
    }
}
