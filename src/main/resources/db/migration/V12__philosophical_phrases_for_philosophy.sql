-- Philosophy cards show classic philosophical sentences (public domain), with
-- their author after " — ". Only replaces the phrases seeded by V11, so any
-- phrases an admin has already edited are kept.
UPDATE site_section SET
    phrases_es = E'Solo sé que no sé nada. — Sócrates\nNadie se baña dos veces en el mismo río. — Heráclito\nPienso, luego existo. — Descartes\nUna vida sin examen no merece ser vivida. — Sócrates\nEl corazón tiene razones que la razón ignora. — Pascal\nConócete a ti mismo. — Máxima de Delfos\nNo es que tengamos poco tiempo, sino que perdemos mucho. — Séneca\n¡Atrévete a saber! — Kant\nEl hombre es la medida de todas las cosas. — Protágoras\nEl asombro es el principio de la filosofía. — Platón',
    phrases_en = E'I know that I know nothing. — Socrates\nNo one steps in the same river twice. — Heraclitus\nI think, therefore I am. — Descartes\nThe unexamined life is not worth living. — Socrates\nThe heart has its reasons which reason knows nothing of. — Pascal\nKnow thyself. — Delphic maxim\nIt is not that we have little time, but that we waste much of it. — Seneca\nDare to know! — Kant\nMan is the measure of all things. — Protagoras\nWonder is the beginning of philosophy. — Plato'
WHERE slug = 'filosofia'
  AND phrases_es = E'Preguntas que no caducan.\nPensar despacio en un mundo que corre.\nToda certeza merece una segunda mirada.\nLa duda como punto de partida.\nIdeas antiguas para problemas nuevos.';
