# Village Quest – NPC-Skins

## Standard für neue Village-Quest-NPCs

Am 26.11.2026 hat der Nutzer die Überarbeitung aus **2.7 Unreleased 17**
als Stilstandard für neue humanoide Village-Quest-NPCs mit eigenem Skin
bestätigt. Die Ansichten von [Nela](views/specialist_nela_0.png),
[Bera](views/specialist_bera_0.png) und [Tarin](views/specialist_tarin_0.png)
sind die Referenz für den ersten spielbaren Entwurf. Liora dient als
zusätzliche Referenz für Augenhöhe und Haarvolumen. Gesicht, Frisur und
Kleidung sollen die jeweilige Figur erkennbar machen.

1. **Entwurf.** Kleidung, Frisur, Kopfbedeckung und Farbpalette passend zur
   Figur wählen. ImageGen kann eine Konzeptvorlage liefern. Das Gesicht
   anschließend Pixel für Pixel im nativen **8×8-Raster** zeichnen. Die
   [Gesichtsstudie](source/faces-2026-11-25.png) zeigt die gewünschte
   Wirkung. Für den Pixelaufbau dient das
   [Skin-Packskript](../../../tools/Pack-LivingWorldSkins.ps1) als Beispiel.
2. **Gesicht und Kopf.** Augen auf gleicher Höhe halten und mit wenigen
   hellen und dunklen Pixeln lesbar machen. Haare und Kopfbedeckung lassen
   die Augen frei. Nase und Mund mit wenigen Pixeln und dezenten
   Hautschatten andeuten. Haaransatz, Ohren und gegebenenfalls Bart sauber
   an die Seiten anschließen. Frisur oder Tuch auf der äußeren Kopfebene
   ausarbeiten, damit die Silhouette sichtbar Volumen bekommt.
3. **Skin und Varianten.** Für das bestehende Classic/Wide-Modell eine
   **64×64-RGBA-Textur** mit vier Pixel breiten Armen, deckenden
   Basisflächen und vollständig transparenten oder deckenden Pixeln auf
   der Overlay-Ebene erstellen. Handflächen und sichtbare Haut an den
   Ärmeln auf die Gesichtsfarben abstimmen. Bei mehreren Varianten Gesicht
   und Frisur als Erkennungsmerkmale beibehalten. Dezente Akzente an der
   Kleidung können über den vorhandenen Auftritts-Seed stabil zugewiesen werden.
4. **Sichtprüfung vor der Integration.** Den fertigen Skin auf dem
   Wide-Modell von vorn, rechts, hinten, links, oben und unten prüfen.
   Vorderansicht in normaler Spielgröße mit den .17-Referenzen vergleichen.
   Auf lesbare Augen, saubere UV-Übergänge, passende Hautfarben und die
   Silhouette achten. PNG-Format und Transparenz mit den vorhandenen
   Asset-Prüfungen absichern.

# Nela, Tarin und Bera

Drei Vorlagen entstanden am 15.11.2026 mit dem integrierten ImageGen. Die
vier Gildenhausgäste und die Haarkanten des Pilgers waren Stilreferenzen
bei der Durchsicht. Die [Originale](source) und die vollständigen Prompts
samt SHA-256 im [Manifest](manifest.json) gehören zum Auditnachweis.

`tools/Pack-LivingWorldSkins.ps1` liest die 16 Panels und setzt sie in die
Classic/Wide-UV-Flächen. Seit 25.11.2026 werden die Köpfe in nativen 8×8-Flächen
gezeichnet. Die zweite Überarbeitung vergleicht die Blickhöhe und das aufgesetzte
Haar mit Lioras vorhandenem Karawanen-Skin. Nela erhält eine ausgewogene
Gesichtseinfassung und silbergraues Volumen, Bera frei sichtbare Augen,
kleinere Ohren und ein erhabenes Haartuch, Tarin einen modellierten Haaransatz
und eine saubere Bartkante. Die Kleidung stammt aus den Originalstudien.
Die Ärmelenden und Handflächen passen zur Hautfarbe.
Die [Gesichtsstudie](source/faces-2026-11-25.png) entstand mit dem eingebauten
ImageGen als Referenz für das Pixelraster. Alle neun PNGs verwenden 64 × 64 RGBA,
opake Basisflächen, vier Texel breite Arme und binäre Overlay-Transparenz.
Der vorhandene Auftritts-Seed hält die drei dezenten Akzente je Person
über Körperwechsel und Reisen stabil.

Die [sechs Richtungen je Variante](views) sind von links nach rechts
Vorderseite, rechte Seite, Rückseite, linke Seite, von oben und von unten.
In der Vorderansicht sind Nelas graues Haar und Schürze, Tarins heller
Kinnfleck und Beras einseitiger Armschutz erkennbar. Die Rückansichten
zeigen Naht und Knoten, Tasche mit Gurt und das rote Haartuch. Die
Unter- und Oberansichten prüfen geschlossene UV-Flächen.
Die vier Grafen- und Herrscher-Ansichten projizieren zusätzlich den
Originalsprecher unter dem jeweiligen Ranghut wie im NPC-Renderer.
Bewegung, normales Blickfeld und Tag-/Nachtlicht in Minecraft **NOT RUN**.

## Odran · Unreleased 23

Odrans Gesicht und Gewand entstanden direkt in den Classic/Wide-UV-Flächen.
Die Robe verbindet indigoblauen Stoff mit einer violetten Schulterpartie,
goldfarbenen Kanten und einer türkis gestickten Rune auf dem Rücken.
Kapuze und Mantel nutzen die äußere Skin-Ebene. Das Gesicht bleibt im
8×8-Raster mit freier Augenlinie und kurzem silbergrauem Bart lesbar.
Die [sechs Ansichten des Skins](views/odran.png) wurden offline geprüft.

## Bauarbeiter · Unreleased 42

Zimmermann und Steinmetzin verwenden jeweils drei dezente, aus der
Projekt-ID zugewiesene Kleidungsakzente. Die ImageGen-Studien bilden
den Ausgangspunkt für die Kleidungsflächen. Gesichter, Haar-Overlay
und Handflächen wurden im nativen Raster gesetzt. Der Zimmermann
trägt kurzes dunkles Haar und einen grauen Bart. Die Steinmetzin
trägt eine kastanienbraune Flechtfrisur, Indigo und eine ockerfarbene
Lederschürze. Das Manifest enthält Prompts und SHA-256.

Reproduzierbar mit dem vorhandenen Packskript und der Option
`-ConstructionWorkers`. Sechs Blickseiten je Variante liegen in
[views](views). Bewegung und Beleuchtung in Minecraft **NOT RUN**.
