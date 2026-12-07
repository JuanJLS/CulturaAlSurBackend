-- Short phrases shown (and rotated) on each card of the "All sections" page.
-- One phrase per line; admins edit them from the sections admin page.
ALTER TABLE site_section ADD COLUMN phrases_es TEXT;
ALTER TABLE site_section ADD COLUMN phrases_en TEXT;

UPDATE site_section SET
    phrases_es = E'Preguntas que no caducan.\nPensar despacio en un mundo que corre.\nToda certeza merece una segunda mirada.\nLa duda como punto de partida.\nIdeas antiguas para problemas nuevos.',
    phrases_en = E'Questions that never expire.\nSlow thinking in a world in a hurry.\nEvery certainty deserves a second look.\nDoubt as a starting point.\nOld ideas for new problems.'
WHERE slug = 'filosofia' AND phrases_es IS NULL;

UPDATE site_section SET
    phrases_es = E'La luz del sur, detenida un instante.\nMirar dos veces antes de disparar.\nLo que el ojo ve y la memoria guarda.\nRetratos de lo cotidiano.\nCada imagen, una pregunta.',
    phrases_en = E'Southern light, held still for an instant.\nLook twice before you shoot.\nWhat the eye sees and memory keeps.\nPortraits of the everyday.\nEvery image, a question.'
WHERE slug = 'fotografia' AND phrases_es IS NULL;

UPDATE site_section SET
    phrases_es = E'Lo común, pensado en común.\nEl debate como forma de cuidado.\nPoder, ciudadanía y palabra.\nLeer la actualidad con calma.\nDesde el sur, otras preguntas.',
    phrases_en = E'The common good, thought through together.\nDebate as a form of care.\nPower, citizenship and speech.\nReading the news without the rush.\nFrom the south, other questions.'
WHERE slug = 'politica' AND phrases_es IS NULL;

UPDATE site_section SET
    phrases_es = E'Historias que viajan hacia el sur.\nLeer es conversar con los ausentes.\nCada página, una puerta.\nVoces nuevas, palabras de siempre.\nLa lentitud de un buen libro.',
    phrases_en = E'Stories that travel south.\nTo read is to talk with the absent.\nEvery page, a door.\nNew voices, timeless words.\nThe slowness of a good book.'
WHERE slug = 'literatura' AND phrases_es IS NULL;
