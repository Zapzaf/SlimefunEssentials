package me.justahuman.slimefun_essentials.utils;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteStreams;
import me.justahuman.slimefun_essentials.SlimefunEssentials;
import me.justahuman.slimefun_essentials.client.RecipeCategory;
import me.justahuman.slimefun_essentials.client.payload.ComponentTypePayload;
import me.justahuman.slimefun_essentials.client.payload.ItemsPayload;
import me.justahuman.slimefun_essentials.client.payload.LoadingStatePayload;
import me.justahuman.slimefun_essentials.client.payload.RecipeCategoriesPayload;
import me.justahuman.slimefun_essentials.client.payload.RecipeDisplayPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

public class Payloads {
    public static final String PLUGIN_ID = "slimefun_server_essentials";
    public static final CustomPacketPayload.Type<ComponentTypePayload> COMPONENT_TYPE_CHANNEL = newChannel("component_types");
    public static final CustomPacketPayload.Type<ItemsPayload> ITEM_CHANNEL = newChannel("items");
    public static final CustomPacketPayload.Type<RecipeDisplayPayload> RECIPE_DISPLAY_CHANNEL = newChannel("recipe_displays");
    public static final CustomPacketPayload.Type<RecipeCategoriesPayload> RECIPE_CATEGORIES_CHANNEL = newChannel("recipe_categories");
    public static final CustomPacketPayload.Type<LoadingStatePayload> LOADING_STATE_CHANNEL = newChannel("loading_state");

    private static final Type RECEIVING_TOAST_TYPE = new Type("receiving_expected_packets");
    private static final Type RECEIVED_TOAST_TYPE = new Type("received_expected_packets");

    private static final int MAX_MESSAGE_SIZE = 32766;
    private static final int SPLIT_MESSAGE_SIZE = MAX_MESSAGE_SIZE - 4 - 4 - 4;
    // Every split message from SlimefunServerEssentials starts with this data version int.
    private static final int DATA_VERSION = 1;
    private static final Map<Class<?>, Integer> PACKET_COUNTS = new HashMap<>();
    private static final Map<Class<?>, Integer> EXPECTED_PACKETS = new HashMap<>();
    private static Runnable onMeetExpected = showToast(RECEIVED_TOAST_TYPE);
    private static boolean metExpected = false;

    private static Runnable showToast(Type type) {
        return () -> Minecraft.getInstance().execute(() -> {
            Component title = Component.translatable("slimefun_essentials.toast." + type.type);
            Component description = Component.translatable("slimefun_essentials.toast." + type.type + ".description",
                    PACKET_COUNTS.getOrDefault(ComponentTypePayload.class, 0),
                    EXPECTED_PACKETS.getOrDefault(ComponentTypePayload.class, 0),
                    PACKET_COUNTS.getOrDefault(ItemsPayload.class, 0),
                    EXPECTED_PACKETS.getOrDefault(ItemsPayload.class, 0),
                    PACKET_COUNTS.getOrDefault(RecipeCategoriesPayload.class, 0),
                    EXPECTED_PACKETS.getOrDefault(RecipeCategoriesPayload.class, 0),
                    PACKET_COUNTS.getOrDefault(RecipeDisplayPayload.class, 0),
                    EXPECTED_PACKETS.getOrDefault(RecipeDisplayPayload.class, 0));
            ToastManager manager = Minecraft.getInstance().gui.toastManager();
            SystemToast existing = manager.getToast(SystemToast.class, type);
            if (existing != null) {
                existing.reset(title, description);
            } else {
                manager.addToast(new SystemToast(type, title, description));
            }
        });
    }

    public static void onMeetExpected(Runnable runnable) {
        Runnable previous = onMeetExpected;
        onMeetExpected = () -> {
            previous.run();
            runnable.run();
        };
    }

    public static boolean metExpected() {
        return metExpected;
    }

    public static void reset() {
        PACKET_COUNTS.clear();
        EXPECTED_PACKETS.clear();
        onMeetExpected = showToast(RECEIVED_TOAST_TYPE);
        metExpected = false;
    }

    public static void expect(LoadingStatePayload payload) {
        EXPECTED_PACKETS.clear();
        EXPECTED_PACKETS.put(ComponentTypePayload.class, payload.typePackets());
        EXPECTED_PACKETS.put(ItemsPayload.class, payload.itemPackets());
        EXPECTED_PACKETS.put(RecipeCategoriesPayload.class, payload.categoryPackets());
        EXPECTED_PACKETS.put(RecipeDisplayPayload.class, payload.displayPackets());
        SlimefunEssentials.LOGGER.info("Expecting {} type packets, {} item packets, {} category packets, and {} display packets",
                EXPECTED_PACKETS.get(ComponentTypePayload.class),
                EXPECTED_PACKETS.get(ItemsPayload.class),
                EXPECTED_PACKETS.get(RecipeCategoriesPayload.class),
                EXPECTED_PACKETS.get(RecipeDisplayPayload.class));
        showToast(RECEIVING_TOAST_TYPE).run();
        checkMetExpected();
    }

    public static void checkMetExpected() {
        showToast(RECEIVING_TOAST_TYPE).run();
        for (Map.Entry<Class<?>, Integer> expected : EXPECTED_PACKETS.entrySet()) {
            if (PACKET_COUNTS.getOrDefault(expected.getKey(), 0) < expected.getValue()) {
                return;
            } else if (PACKET_COUNTS.getOrDefault(expected.getKey(), 0) > expected.getValue()) {
                SlimefunEssentials.LOGGER.warn("Received more packets than expected for {}", expected.getKey().getSimpleName());
            }
        }

        metExpected = !EXPECTED_PACKETS.isEmpty();
        if (metExpected) {
            SlimefunEssentials.LOGGER.info("Received every expected packet");
            RecipeCategory.finalizeCategories();
            Minecraft.getInstance().execute(onMeetExpected);
            onMeetExpected = showToast(RECEIVED_TOAST_TYPE);
        }
    }

    public static <P extends CustomPacketPayload> CustomPacketPayload.Type<P> newChannel(String channel) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(PLUGIN_ID, channel));
    }

    public static <P extends CustomPacketPayload>StreamCodec<FriendlyByteBuf, P> newSplitCodec(Function<ByteArrayDataInput, P> decoder, P empty) {
        return new StreamCodec<>() {
            private final Map<Integer, byte[][]> received = new HashMap<>();

            @Override
            public void encode(FriendlyByteBuf buf, P value) {}

            @Override
            public P decode(FriendlyByteBuf buf) {
                try {
                    return decodeInternal(buf);
                } catch (Throwable e) {
                    SlimefunEssentials.LOGGER.error("Failed to decode {} payload", empty.getClass().getSimpleName(), e);
                    throw e;
                }
            }

            private P decodeInternal(FriendlyByteBuf buf) {
                PACKET_COUNTS.compute(empty.getClass(), (k, v) -> v == null ? 1 : v + 1);

                byte[] bytes = new byte[buf.readableBytes()];
                for (int i = 0; i < bytes.length; i++) {
                    bytes[i] = buf.readByte();
                }

                int id = readInt(bytes, 0);
                int pieces = readInt(bytes, 4);
                int piece = readInt(bytes, 8);
                byte[] pieceBytes = new byte[bytes.length - 12];
                System.arraycopy(bytes, 12, pieceBytes, 0, pieceBytes.length);
                byte[][] piecesBytes = received.computeIfAbsent(id, k -> new byte[pieces][]);
                piecesBytes[piece] = pieceBytes;

                boolean complete = true;
                for (byte[] totalMessagePiece : piecesBytes) {
                    if (totalMessagePiece == null) {
                        complete = false;
                        break;
                    }
                }

                if (complete) {
                    byte[] totalBytes = new byte[pieces * SPLIT_MESSAGE_SIZE];
                    for (int i = 0; i < pieces; i++) {
                        System.arraycopy(piecesBytes[i], 0, totalBytes, i * SPLIT_MESSAGE_SIZE, piecesBytes[i].length);
                    }
                    received.remove(id);
                    ByteArrayDataInput input = ByteStreams.newDataInput(totalBytes);
                    int version = input.readInt();
                    if (version != DATA_VERSION) {
                        SlimefunEssentials.LOGGER.warn("Server sent data version {}, expected {}; recipes may not load correctly", version, DATA_VERSION);
                    }
                    return decoder.apply(input);
                }
                return empty;
            }
        };
    }

    private static int readInt(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) << 24 | (bytes[offset + 1] & 0xFF) << 16 | (bytes[offset + 2] & 0xFF) << 8 | (bytes[offset + 3] & 0xFF);
    }

    public static <P extends CustomPacketPayload>StreamCodec<FriendlyByteBuf, P> newCodec(Function<ByteArrayDataInput, P> decoder) {
        return StreamCodec.ofMember((value, buf) -> {}, buf -> {
            byte[] bytes = new byte[buf.readableBytes()];
            for (int i = 0; i < bytes.length; i++) {
                bytes[i] = buf.readByte();
            }
            return decoder.apply(ByteStreams.newDataInput(bytes));
        });
    }

    private static class Type extends SystemToast.SystemToastId {
        final String type;

        public Type(String type) {
            this.type = type;
        }
    }
}
