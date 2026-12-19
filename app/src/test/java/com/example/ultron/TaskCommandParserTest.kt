package com.example.ultron

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskCommandParserTest {
    @Test fun parsesTaskCreation() {
        assertEquals(TaskCommand.Add("revise science"), TaskCommandParser.parse("add task revise science"))
        assertEquals(TaskCommand.Add("finish project"), TaskCommandParser.parse("Create task finish project"))
    }

    @Test fun parsesTaskListingAndCleanup() {
        assertEquals(TaskCommand.List, TaskCommandParser.parse("show tasks"))
        assertEquals(TaskCommand.ClearCompleted, TaskCommandParser.parse("clear completed tasks"))
    }

    @Test fun parsesCompleteAndDeleteByNumber() {
        assertEquals(TaskCommand.Complete(12), TaskCommandParser.parse("complete task #12"))
        assertEquals(TaskCommand.Delete(3), TaskCommandParser.parse("remove task 3"))
    }

    @Test fun parsesTaskEditingAndDailyBriefing() {
        assertEquals(TaskCommand.Edit(4, "prepare notes"), TaskCommandParser.parse("edit task #4 to prepare notes"))
        assertEquals(TaskCommand.Briefing, TaskCommandParser.parse("daily briefing"))
        assertEquals(TaskCommand.List, TaskCommandParser.parse("show my tasks"))
    }

    @Test fun ignoresUnrelatedCommandsAndEmptyTasks() {
        assertNull(TaskCommandParser.parse("hello"))
        assertNull(TaskCommandParser.parse("add task "))
    }
}
