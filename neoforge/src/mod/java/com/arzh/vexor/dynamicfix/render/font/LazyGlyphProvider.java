package com.arzh.vexor.dynamicfix.render.font;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.GlyphProvider;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.MapCodec;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.client.gui.font.providers.GlyphProviderDefinition;
import net.minecraft.client.gui.font.providers.GlyphProviderType;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.ref.SoftReference;
import java.util.function.Function;

/**
 * Defers loading a glyph provider (and its textures) until a glyph is
 * actually requested, and holds it softly so it can be reclaimed and
 * reloaded under memory pressure. A failed load behaves as an empty
 * provider rather than an error.
 */
public class LazyGlyphProvider implements GlyphProvider {
    private final GlyphProviderDefinition.Loader loader;
    private final ResourceManager resources;
    private SoftReference<GlyphProvider> loaded = new SoftReference<>(null);

    LazyGlyphProvider(GlyphProviderDefinition.Loader loader, ResourceManager resources) {
        this.loader = loader;
        this.resources = resources;
    }

    private synchronized @Nullable GlyphProvider provider() {
        GlyphProvider current = loaded.get();
        if (current != null) {
            return current;
        }
        try {
            current = loader.load(resources);
        } catch (IOException failure) {
            return null;
        }
        loaded = new SoftReference<>(current);
        return current;
    }

    @Override
    public @Nullable GlyphInfo getGlyph(int character) {
        GlyphProvider current = provider();
        return current == null ? null : current.getGlyph(character);
    }

    @Override
    public IntSet getSupportedGlyphs() {
        GlyphProvider current = provider();
        return current == null ? IntSet.of() : current.getSupportedGlyphs();
    }

    @Override
    public void close() {
        GlyphProvider current = loaded.get();
        if (current != null) {
            current.close();
        }
    }

    /** Definition wrapper that swaps the real loader for a lazy one. */
    private static final class Definition implements GlyphProviderDefinition {
        private final GlyphProviderDefinition wrapped;

        Definition(GlyphProviderDefinition wrapped) {
            this.wrapped = wrapped;
        }

        @Override
        public GlyphProviderType type() {
            return wrapped.type();
        }

        @Override
        public Either<Loader, Reference> unpack() {
            return wrapped.unpack().mapBoth(
                    loader -> manager -> new LazyGlyphProvider(loader, manager),
                    Function.identity());
        }

        @SuppressWarnings("unchecked")
        <T extends GlyphProviderDefinition> T unwrap() {
            return (T) wrapped;
        }
    }

    public static MapCodec<? extends GlyphProviderDefinition> wrap(
            MapCodec<? extends GlyphProviderDefinition> codec) {
        return codec.xmap(Definition::new, Definition::unwrap);
    }
}
