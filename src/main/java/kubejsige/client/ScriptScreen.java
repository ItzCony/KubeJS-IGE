package kubejsige.client;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import kubejsige.Net;

/** A script to read, with the places marked that change a tag. */
final class ScriptScreen extends Modal {
    private final List<String> lines;
    private final Set<Integer> marked;
    /** Whether the first mark was scrolled to. */
    private boolean found;

    ScriptScreen(String file, String text, List<Net.Place> places) {
        super(Component.literal(file));
        this.lines = text.replace("\t", "    ").lines().toList();
        this.marked = places.stream().filter(p -> p.file().equals(file)).map(Net.Place::line).collect(Collectors.toSet());
    }

    /** The only script, or one of them after a question. */
    static void open(List<Net.Place> places) {
        if (places.size() == 1) {
            EditorClient.read(places.getFirst().file(), places);
        } else if (!places.isEmpty()) {
            new ChoiceModal(Component.translatable("kubejsige.scripts"), places.stream().map(p -> choice(p.file(), ":" + p.line(), List.of(p))).toList(), false).open();
        }
    }

    /** The name of the file comes first, as the folders are mostly the same. */
    static ChoiceModal.Choice choice(String file, String line, List<Net.Place> places) {
        int name = file.lastIndexOf('/') + 1;
        return new ChoiceModal.Choice(Component.literal(file.substring(name) + line), Component.literal(file.substring(0, name)),
                (g, x, y) -> Ui.icon(g, Ui.Icon.SCRIPT, x + 2, y + 2, 12, Ui.MUTED), () -> false, () -> EditorClient.read(file, places));
    }

    @Override
    protected void init() {
        this.middle(560, 400);
        this.addRenderableWidget(new Lines(this.left + 10, this.top + HEAD, this.panelWidth - 16, this.panelHeight - HEAD - 10));
    }

    private final class Lines extends Pane {
        private static final int ROW = 11;

        private Lines(int x, int y, int w, int h) {
            super(x, y, w, h, ScriptScreen.this.title);
        }

        @Override
        protected void draw(GuiGraphics g, int top, int mouseX, int mouseY) {
            List<String> lines = ScriptScreen.this.lines;
            this.scroll.content(lines.size() * ROW);
            if (!ScriptScreen.this.found) {
                ScriptScreen.this.found = true;
                ScriptScreen.this.marked.stream().min(Integer::compare).ifPresent(line -> this.scroll.jump((line - 1) * ROW - this.height / 2.0));
            }
            int number = Ui.font().width(String.valueOf(lines.size()));
            int x = this.getX() + number + 10;
            int room = this.scroll.room() - number - 14;
            for (int i = Math.max(0, (this.getY() - top) / ROW); i < lines.size() && top + i * ROW < this.getY() + this.height; i++) {
                int y = top + i * ROW;
                if (ScriptScreen.this.marked.contains(i + 1)) {
                    Ui.round(g, this.getX(), y, this.scroll.room() - 2, ROW, 3, Ui.mix(Ui.PANEL, Ui.GOLD, 0.25F));
                }
                String count = String.valueOf(i + 1);
                Ui.text(g, Component.literal(count), this.getX() + 4 + number - Ui.font().width(count), y + 2, Ui.tone(0xFF7F769A));
                Component line = Component.literal(lines.get(i));
                Ui.text(g, line, x, y + 2, room, lines.get(i).stripLeading().startsWith("//") ? Ui.MUTED : Ui.TEXT);
                if (mouseY >= y && mouseY < y + ROW && mouseX >= x && Ui.font().width(line) > room) {
                    Ui.tooltip(Ui.font().getSplitter().splitLines(lines.get(i).strip(), 300, net.minecraft.network.chat.Style.EMPTY).stream()
                            .map(part -> (Component) Component.literal(part.getString())).toList());
                }
            }
        }

        @Override
        protected boolean press(double x, double y, int button) {
            return false;
        }
    }
}
