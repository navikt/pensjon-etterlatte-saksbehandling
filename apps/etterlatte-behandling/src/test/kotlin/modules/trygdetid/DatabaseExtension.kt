package no.nav.etterlatte.modules.trygdetid

import no.nav.etterlatte.GenerellDatabaseExtension
import no.nav.etterlatte.ResetDatabaseStatement

@ResetDatabaseStatement(
    """
    TRUNCATE trygdetid CASCADE;
    TRUNCATE trygdeavtale CASCADE;
""",
)
class DatabaseExtension : GenerellDatabaseExtension()
