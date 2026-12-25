package turing;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static turing.Engine.*;
import java.nio.file.*;
import java.util.*;
class EngineTest {
 @Test void expandedRegressionSuite() throws Exception { RegressionSuite.runAll(); }
 @Test void increment()throws Exception{var d=Main.parse(Files.readAllLines(Path.of("examples/increment.tm")));for(String input:List.of("0","1","1011","111")){var m=new Machine(d,input);assertEquals(Status.ACCEPTED,m.run(100));assertEquals(Integer.toBinaryString(Integer.parseInt(input,2)+1),m.tape(0).contents());while(m.undo()){}assertEquals(input,m.tape(0).contents());assertEquals(0,m.steps());}}
 @Test void bounded(){var d=Main.parse(List.of("q0 _ q0 _ R"));var m=new Machine(d,"");assertEquals(Status.LIMIT,m.run(10));assertEquals(10,m.steps());}
 @Test void branching(){var d=Main.parse(List.of("q0 _ reject _ S","q0 _ accept 1 S"));assertEquals(Status.ACCEPTED,Engine.search(d,"",10).status());}
 @Test void multipleTapes(){var d=Main.parse(List.of("tapes 2","q0 1_ accept 11 SR"));var m=new Machine(d,"1");assertEquals(Status.ACCEPTED,m.run(1));assertEquals("1",m.tape(1).contents());}
 @Test void repeatedConfigurationDoesNotConsumeBudget(){var d=Main.parse(List.of("q0 _ q0 _ S"));var r=Engine.search(d,"",100);assertEquals(Status.LIMIT,r.status());assertEquals(1,r.expanded());}
 @Test void cycleDoesNotHideAcceptingBranch(){var d=Main.parse(List.of("q0 _ q0 _ S","q0 _ accept 1 S"));assertEquals(Status.ACCEPTED,Engine.search(d,"",2).status());}
 @Test void tapeWindow(){var t=new Tape();t.write('1');t.move(Move.L);t.write('0');assertEquals("_01_",t.window(-2,4));assertThrows(IllegalArgumentException.class,()->t.window(0,-1));assertThrows(ArithmeticException.class,()->t.window(Long.MAX_VALUE,2));}
}
