package turing;
import java.util.*;
public final class Engine {
 public enum Move { L,R,S }
 public enum Status { RUNNING, ACCEPTED, REJECTED, UNDEFINED, LIMIT }
 public record Key(String state,List<Character> read) { public Key { read=List.copyOf(read); } }
 public record Rule(String next,List<Character> write,List<Move> moves) { public Rule { write=List.copyOf(write); moves=List.copyOf(moves); } }
 public record Definition(int tapes,String start,String accept,String reject,Map<Key,List<Rule>> rules) {
 public Definition { if(tapes<1 || Set.of(start,accept,reject).size()!=3) throw new IllegalArgumentException(); var copy=new HashMap<Key,List<Rule>>(); rules.forEach((k,v)->{if(k.read().size()!=tapes) throw new IllegalArgumentException("read arity"); for(var r:v) if(r.write().size()!=tapes||r.moves().size()!=tapes) throw new IllegalArgumentException("rule arity"); copy.put(k,List.copyOf(v));}); rules=Map.copyOf(copy); }
 }
 public static final class Tape {
 private final NavigableMap<Long,Character> cells=new TreeMap<>(); private long head;
 public char read(){return cells.getOrDefault(head,'_');}
 public long head(){return head;}
 public void write(char c){if(c=='_')cells.remove(head);else cells.put(head,c);}
 public void move(Move m){head=Math.addExact(head,m==Move.L?-1:m==Move.R?1:0);}
 public String window(long start,int length){if(length<0||length>1000000)throw new IllegalArgumentException("Invalid window length");if(length>0)Math.addExact(start,length-1L);var b=new StringBuilder(length);for(int i=0;i<length;i++)b.append(cells.getOrDefault(start+i,'_'));return b.toString();}
 public Tape copy(){var t=new Tape();t.cells.putAll(cells);t.head=head;return t;}
 public Map<Long,Character> cells(){return Map.copyOf(cells);}
 public String contents(){if(cells.isEmpty())return ""; if(java.math.BigInteger.valueOf(cells.lastKey()).subtract(java.math.BigInteger.valueOf(cells.firstKey())).compareTo(java.math.BigInteger.valueOf(999999))>0)throw new IllegalStateException("Tape span exceeds rendering limit");var b=new StringBuilder();for(long i=cells.firstKey();;i++){b.append(cells.getOrDefault(i,'_'));if(i==cells.lastKey())break;}return b.toString();}
 }
 public static final class Machine {
 private final Definition def; private List<Tape> tapes; private String state; private long steps; private Status status=Status.RUNNING;
 private record Undo(String state,Status status,List<Character> old,List<Move> moves){}
 private final Deque<Undo> history=new ArrayDeque<>();
 public Machine(Definition d,String input){def=d;state=d.start();tapes=new ArrayList<>();for(int i=0;i<d.tapes();i++)tapes.add(new Tape());var t=tapes.get(0);for(char c:input.toCharArray()){t.write(c);t.move(Move.R);}t.head=0;}
 public String state(){return state;} public long steps(){return steps;} public Status status(){return status;} public Tape tape(int i){return tapes.get(i).copy();}
 private List<Character> read(){return tapes.stream().map(Tape::read).toList();}
 public List<Rule> choices(){return status==Status.RUNNING?def.rules().getOrDefault(new Key(state,read()),List.of()):List.of();}
 public Status step(int choice){if(status!=Status.RUNNING)return status;var rules=choices();if(rules.isEmpty()){status=Status.UNDEFINED;return status;}var r=rules.get(choice);Math.incrementExact(steps);for(int i=0;i<tapes.size();i++){var move=r.moves().get(i);Math.addExact(tapes.get(i).head(),move==Move.L?-1:move==Move.R?1:0);}history.push(new Undo(state,status,read(),r.moves()));for(int i=0;i<tapes.size();i++){tapes.get(i).write(r.write().get(i));tapes.get(i).move(r.moves().get(i));}state=r.next();steps++;status=state.equals(def.accept())?Status.ACCEPTED:state.equals(def.reject())?Status.REJECTED:Status.RUNNING;return status;}
 public boolean undo(){if(status==Status.UNDEFINED){status=Status.RUNNING;return true;}if(history.isEmpty())return false;var u=history.pop();for(int i=0;i<tapes.size();i++){var m=u.moves().get(i);tapes.get(i).move(m==Move.L?Move.R:m==Move.R?Move.L:Move.S);tapes.get(i).write(u.old().get(i));}state=u.state();status=u.status();steps--;return true;}
 public Status run(long limit){if(limit<0)throw new IllegalArgumentException();for(long i=0;i<limit&&status==Status.RUNNING;i++){if(choices().size()>1)throw new IllegalStateException("Use search for nondeterminism");step(0);}return status==Status.RUNNING?Status.LIMIT:status;}
 private Machine fork(){var m=new Machine(def,"");m.state=state;m.steps=steps;m.status=status;m.tapes=tapes.stream().map(Tape::copy).toList();return m;}
 }
 private record TapeState(long head,Map<Long,Character> cells){}
 private record Configuration(String state,List<TapeState> tapes){}
 private static Configuration configuration(Machine m){return new Configuration(m.state(),m.tapes.stream().map(t->new TapeState(t.head(),t.cells())).toList());}
 public record SearchResult(Status status,long expanded,Machine witness){}
 public static SearchResult search(Definition d,String input,int budget){if(budget<1)throw new IllegalArgumentException();var queue=new ArrayDeque<Machine>();var initial=new Machine(d,input);queue.add(initial);var visited=new HashSet<Configuration>();visited.add(configuration(initial));long expanded=0;boolean cycle=false;while(!queue.isEmpty()&&expanded<budget){var m=queue.remove();expanded++;if(m.status()==Status.ACCEPTED)return new SearchResult(Status.ACCEPTED,expanded,m);var choices=m.choices();for(int i=0;i<choices.size();i++){var child=m.fork();child.step(i);if(visited.add(configuration(child)))queue.add(child);else cycle=true;}}return new SearchResult(queue.isEmpty()&&!cycle?Status.REJECTED:Status.LIMIT,expanded,null);}
}
