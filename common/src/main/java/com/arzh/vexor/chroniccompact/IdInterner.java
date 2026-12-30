package com.arzh.vexor.chroniccompact;
import java.util.ArrayList;import java.util.HashMap;import java.util.List;import java.util.Objects;
/** Interns immutable descriptors to dense int ids (0..n-1) and back.
 * Equal values share one id and one stored instance, so hot data stores the int, not the object.
 * Only intern immutable values. Synchronized: safe to share, but prefer confining lookups to setup/reload. */
public final class IdInterner<T> {
    private final HashMap<T,Integer> ids=new HashMap<>();
    private final ArrayList<T> values=new ArrayList<>();
    public synchronized int intern(T value){
        Objects.requireNonNull(value,"value");
        Integer id=ids.get(value); if(id!=null)return id;
        int fresh=values.size(); values.add(value); ids.put(value,fresh); return fresh;
    }
    /** Id of an already-interned value, or -1. Never creates an entry. */
    public synchronized int idOf(T value){Integer id=ids.get(value);return id==null?-1:id;}
    public synchronized T value(int id){
        if(id<0||id>=values.size())throw new IndexOutOfBoundsException("id "+id+" of "+values.size());
        return values.get(id);
    }
    public synchronized int size(){return values.size();}
    public synchronized List<T> values(){return List.copyOf(values);}
    /** Drops all ids. Existing int ids become invalid: only call on full reload/world change. */
    public synchronized void clear(){ids.clear();values.clear();}
}
