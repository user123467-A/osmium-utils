package statshud;

/** Put on every flat particle by SingleQuadParticleMixin, so it remembers which kind it is. */
public interface SizedParticle {
	void statshud$setKind(Tweaks.Particle kind);
}
