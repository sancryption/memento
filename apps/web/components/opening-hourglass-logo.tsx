export function OpeningHourglassLogo({
  size = 80,
  className = '',
}: {
  size?: number;
  className?: string;
}) {
  return (
    <span
      role="img"
      aria-label="Memento logo"
      className={`opening-hourglass ${className}`}
      style={{ width: size, height: size }}
    >
      <img
        src="/brand/memento-logo-sand-top.png"
        alt=""
        aria-hidden="true"
        draggable={false}
        className="opening-hourglass-layer opening-hourglass-sand-top"
      />
      <img
        src="/brand/memento-logo-droplet.png"
        alt=""
        aria-hidden="true"
        draggable={false}
        className="opening-hourglass-layer opening-hourglass-droplet"
      />
      <span className="opening-hourglass-layer opening-hourglass-lower-clip" aria-hidden="true">
        <img
          src="/brand/memento-logo-sand-bottom.png"
          alt=""
          aria-hidden="true"
          draggable={false}
          className="opening-hourglass-layer opening-hourglass-sand-bottom"
        />
      </span>
      <span className="opening-hourglass-layer opening-hourglass-frame" aria-hidden="true" />
    </span>
  );
}
