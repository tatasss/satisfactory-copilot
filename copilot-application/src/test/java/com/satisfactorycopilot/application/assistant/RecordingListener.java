package com.satisfactorycopilot.application.assistant;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Écouteur de test : garde ce qu'il reçoit, et devient « annulé » quand la condition donnée le dit. */
final class RecordingListener implements AssistantListener {

    final StringBuilder text = new StringBuilder();
    final List<String> tools = new ArrayList<>();
    final List<Done> done = new ArrayList<>();
    final List<ModelReply.Usage> failed = new ArrayList<>();
    int alive;
    private final BooleanSupplier cancelled;

    RecordingListener() {
        this(() -> false);
    }

    RecordingListener(BooleanSupplier cancelled) {
        this.cancelled = cancelled;
    }

    @Override
    public void text(String delta) {
        text.append(delta);
    }

    @Override
    public void tool(String name, String label) {
        tools.add(name + "=" + label);
    }

    @Override
    public void done(Done done) {
        this.done.add(done);
    }

    @Override
    public void alive() {
        alive++;
    }

    @Override
    public void failed(ModelReply.Usage usage) {
        failed.add(usage);
    }

    @Override
    public boolean cancelled() {
        return cancelled.getAsBoolean();
    }
}
