package org.tauasa.faux.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** What the About dialog says about the build. */
class BuildInfoTest {

    @Test
    void aDeployedBuildLinksItsCommit() {
        BuildInfo info = new BuildInfo("v1.2.3[20260131-1745]", "1.2.3", "20260131-1745",
                "9543f7bed11ae5c63799bf1c4734bb343ac2ce11", "0.5.0");
        assertEquals("9543f7b", info.shortCommit());
        assertEquals("https://github.com/tauasa/faux-person-web/commit/9543f7bed11ae5c63799bf1c4734bb343ac2ce11",
                info.commitUrl());
        assertEquals("1.2.3", info.version());
        assertEquals("0.5.0", info.fauxPersonVersion());
    }

    @Test
    void aLocalBuildHasNoCommitLink() {
        BuildInfo info = new BuildInfo("v1", "1", "t", "local", "0.5.0");
        assertEquals("local", info.shortCommit());
        assertNull(info.commitUrl());
    }

    @Test
    void anythingButAHexCommitIsNeverLinked() {
        assertNull(new BuildInfo("v1", "1", "t", "main\"><script>", "0.5.0").commitUrl());
    }

    /** Run from an IDE, Maven hasn't filled the values in. */
    @Test
    void unfilledValuesFallBack() {
        BuildInfo info = new BuildInfo("v@project.version@", "@project.version@", "@build.time@", "@build.id@",
                "@faux-person.version@");
        assertEquals("dev", info.version());
        assertEquals("unknown", info.buildTime());
        assertEquals("local", info.shortCommit());
        assertNull(info.commitUrl());
        assertEquals("unknown", info.fauxPersonVersion());
    }
}
