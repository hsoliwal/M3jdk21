// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tornado;

import jdk.internal.m3.cpugpu.Rv32iBatch;
import jdk.internal.m3.cpugpu.Rv32iBulkExecutor;
import jdk.internal.m3.cpugpu.Rv32iBulkReceipt;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import jdk.internal.vm.parallel.BulkExecution;
import jdk.internal.vm.parallel.BulkExecutorProvider;
import jdk.internal.vm.parallel.BulkTask;

/**
 * Optional M3JDK adapter from the internal bulk scheduler contract to the verified TornadoVM
 * RV32IM provider. The input batch is never mutated; execution happens on a private copy.
 */
public final class Rv32iBulkExecutorAdapter implements BulkExecutorProvider {
    public static final String OPERATION_ID = "m3.rv32im.slice";
    public static final String INPUT_BATCH = "batch";
    public static final String INPUT_BUDGET = "instructionBudget";
    public static final String OUTPUT_BATCH = "batch";

    public enum Mode {
        CPU("cpu-rv32im", 10),
        TORNADO_VERIFIED("tornado-rv32im", 100);

        private final String provider;
        private final int priority;

        Mode(String provider, int priority) {
            this.provider = provider;
            this.priority = priority;
        }

        String provider() {
            return provider;
        }

        int priority() {
            return priority;
        }
    }

    private final Mode mode;
    private final Rv32iBulkExecutor delegate;

    public Rv32iBulkExecutorAdapter(Mode mode) {
        this(mode, new Rv32iBulkExecutor());
    }

    Rv32iBulkExecutorAdapter(Mode mode, Rv32iBulkExecutor delegate) {
        this.mode = Objects.requireNonNull(mode, "mode");
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    @Override
    public String id() {
        return mode.provider();
    }

    @Override
    public int priority() {
        return mode.priority();
    }

    @Override
    public boolean supports(BulkTask task) {
        Objects.requireNonNull(task, "task");
        return OPERATION_ID.equals(task.operationId())
                && task.inputs().equals(List.of(INPUT_BATCH, INPUT_BUDGET))
                && task.outputs().equals(List.of(OUTPUT_BATCH))
                && (mode == Mode.CPU
                        ? task.localWork() == 0
                        : task.localWork() >= 1 && task.localWork() <= Integer.MAX_VALUE);
    }

    @Override
    public BulkExecution execute(BulkTask task, Map<String, Object> values) {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(values, "values");
        requireTaskSchema(task, values);
        Object batchValue = values.get(INPUT_BATCH);
        Object budgetValue = values.get(INPUT_BUDGET);
        Rv32iBatch input = requireBatch(batchValue);
        int budget = requireBudget(budgetValue);
        requireWorkItems(task, input);

        Rv32iBatch output = input.copy();
        Rv32iBulkReceipt receipt = executeBatch(task, output, budget);

        return new BulkExecution(
                Map.of(OUTPUT_BATCH, output),
                mode.provider(),
                receipt.root());
    }

    private void requireTaskSchema(BulkTask task, Map<String, Object> values) {
        if (!supports(task)) {
            throw new IllegalArgumentException("unsupported RV32IM bulk task");
        }
        if (!values.keySet().equals(Set.of(INPUT_BATCH, INPUT_BUDGET))) {
            throw new IllegalArgumentException("RV32IM bulk schema");
        }
    }

    private static Rv32iBatch requireBatch(Object batchValue) {
        if (!(batchValue instanceof Rv32iBatch input)) {
            throw new IllegalArgumentException("batch");
        }
        return input;
    }

    private static int requireBudget(Object budgetValue) {
        if (!(budgetValue instanceof Integer budget) || budget < 1) {
            throw new IllegalArgumentException("instructionBudget");
        }
        return budget;
    }

    private static void requireWorkItems(BulkTask task, Rv32iBatch input) {
        if (task.workItems() != input.coreCount()) {
            throw new IllegalArgumentException("workItems/coreCount mismatch");
        }
    }

    private Rv32iBulkReceipt executeBatch(BulkTask task, Rv32iBatch output, int budget) {
        if (mode == Mode.CPU) {
            if (task.localWork() != 0) {
                throw new IllegalArgumentException("CPU localWork must be zero");
            }
            return delegate.executeCpu(output, budget);
        } else {
            Rv32iBulkReceipt receipt;
            if (task.localWork() < 1 || task.localWork() > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Tornado localWork");
            }
            try {
                receipt = delegate.executeVerifiedTornado(
                        output,
                        budget,
                        Math.toIntExact(task.localWork()));
            } catch (RuntimeException | Error failure) {
                throw failure;
            } catch (Exception failure) {
                throw new IllegalStateException("TornadoVM RV32IM execution failed", failure);
            }
            if (receipt.mode() != Rv32iBulkReceipt.Mode.TORNADO_VERIFIED) {
                throw new IllegalStateException("unverified TornadoVM receipt");
            }
            return receipt;
        }
    }
}
