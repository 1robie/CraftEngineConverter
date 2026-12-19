package fr.robie.craftengineconverter;

import io.papermc.paper.plugin.loader.PluginClasspathBuilder;
import io.papermc.paper.plugin.loader.PluginLoader;
import io.papermc.paper.plugin.loader.library.impl.MavenLibraryResolver;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.repository.RemoteRepository;

public class CraftEngineConverterLoader implements PluginLoader {

    /** Paper's own default for MAVEN_CENTRAL_DEFAULT_MIRROR: it asks plugins not to hit Maven Central directly. */
    private static final String FALLBACK_MAVEN_CENTRAL_MIRROR = "https://maven-central.storage-download.googleapis.com/maven2";

    @Override
    public void classloader(PluginClasspathBuilder classpathBuilder) {
        final MavenLibraryResolver resolver = new MavenLibraryResolver();
        resolver.addRepository(new RemoteRepository.Builder(
                "central", "default", mavenCentralMirror()
        ).build());

        resolver.addDependency(new Dependency(
                new DefaultArtifact("org.reflections:reflections:0.10.2"),
                null
        ));

        classpathBuilder.addLibrary(resolver);
    }

    /**
     * {@code MavenLibraryResolver.MAVEN_CENTRAL_DEFAULT_MIRROR} is not there on every supported server:
     * the final 1.21.4 build and 1.21.5 lack it, although the 1.21.4 API jar has it. It is computed at
     * runtime (a system property can override it), so javac does not inline it, and a direct reference
     * throws NoSuchFieldError while Paper registers plugins - which stops every plugin from loading, not
     * just this one. Read it when it exists, otherwise use the value Paper defaults it to.
     */
    private static String mavenCentralMirror() {
        try {
            Object value = MavenLibraryResolver.class.getField("MAVEN_CENTRAL_DEFAULT_MIRROR").get(null);
            if (value instanceof String mirror && !mirror.isBlank()) {
                return mirror;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Field missing on this server version.
        }
        return FALLBACK_MAVEN_CENTRAL_MIRROR;
    }
}
