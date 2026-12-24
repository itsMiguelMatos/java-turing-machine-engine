package turing;
import java.nio.file.*;
import java.util.*;
import static turing.Engine.*;
public class Main {
 public static Definition parse(List<String> lines){int tapes=1;String start="q0",accept="accept",reject="reject";var rules=new HashMap<Key,List<Rule>>();
 int lineNumber=0;var directives=new HashSet<String>();
 for(String raw:lines){lineNumber++;try{String line=raw.split("#",2)[0].strip();if(line.isEmpty())continue;String[] p=line.split("\\s+");if(Set.of("tapes","start","accept","reject").contains(p[0])&&(p.length!=2||!directives.add(p[0])))throw new IllegalArgumentException("Invalid or repeated directive");switch(p[0]){case "tapes"->tapes=Integer.parseInt(p[1]);case "start"->start=p[1];case "accept"->accept=p[1];case "reject"->reject=p[1];default->{if(p.length!=5)throw new IllegalArgumentException(line);var key=new Key(p[0],chars(p[1]));var moves=p[4].chars().mapToObj(c->Move.valueOf(String.valueOf((char)c))).toList();rules.computeIfAbsent(key,k->new ArrayList<>()).add(new Rule(p[2],chars(p[3]),moves));}}}catch(IllegalArgumentException e){throw new IllegalArgumentException("Line "+lineNumber+": "+e.getMessage(),e);}}return new Definition(tapes,start,accept,reject,rules);}
 private static List<Character> chars(String s){return s.chars().mapToObj(c->(char)c).toList();}
 public static void main(String[] args)throws Exception{if(args.length<2){System.out.println("Usage: java -jar engine.jar machine.tm input [limit] [search]");return;}var d=parse(Files.readAllLines(Path.of(args[0])));int limit=args.length>2?Integer.parseInt(args[2]):10000;if(args.length>3&&args[3].equals("search")){var r=Engine.search(d,args[1],limit);System.out.println(r.status()+" expanded="+r.expanded());if(r.witness()!=null)System.out.println(r.witness().tape(0).contents());return;}var m=new Machine(d,args[1]);System.out.println(m.run(limit)+" steps="+m.steps()+" state="+m.state());for(int i=0;i<d.tapes();i++)System.out.println("tape "+i+": "+m.tape(i).contents()+" head="+m.tape(i).head());}
}
