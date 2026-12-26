package com.arzh.vexor.startup;
import java.util.*;
/**
 * Orders startup tasks: priority desc, cost asc, registration order.
 * Greedy fill of the budget; remainder deferred. Progress guarantee: the
 * single highest-priority task is always scheduled even if it alone
 * exceeds the budget. Pure function, deterministic.
 */
public final class StartupPlanner {
    public record PlannedTask(String id,int priority,long costUnits,int sequence){
        public PlannedTask{
            Objects.requireNonNull(id);
            if(costUnits<=0) costUnits=1; // estimates floored at 1 unit
        }
    }
    public record Plan(List<PlannedTask> scheduled,List<PlannedTask> deferred,long scheduledCost){
        public Plan{ scheduled=List.copyOf(scheduled); deferred=List.copyOf(deferred); }
    }
    private StartupPlanner(){}
    public static Plan plan(List<PlannedTask> tasks,StartupBudget budget){
        Objects.requireNonNull(tasks); Objects.requireNonNull(budget);
        List<PlannedTask> ordered=new ArrayList<>(tasks);
        ordered.sort(Comparator.comparingInt(PlannedTask::priority).reversed()
            .thenComparingLong(PlannedTask::costUnits)
            .thenComparingInt(PlannedTask::sequence));
        List<PlannedTask> scheduled=new ArrayList<>(), deferred=new ArrayList<>();
        long used=0;
        for(PlannedTask t:ordered){
            if(scheduled.isEmpty() || used+t.costUnits()<=budget.units()){
                scheduled.add(t); used+=t.costUnits();
            } else deferred.add(t);
        }
        return new Plan(scheduled,deferred,used);
    }
}
