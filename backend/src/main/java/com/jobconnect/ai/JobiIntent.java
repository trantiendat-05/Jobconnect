package com.jobconnect.ai;

/** Conversation intents, not recruitment/database statuses. */
public enum JobiIntent {
    GENERAL_CHAT,
    JOB_SEARCH,
    JOB_DETAIL,
    CAREER_ADVICE,
    CV_ADVICE,
    INTERVIEW_PREPARATION,
    SALARY_ADVICE,
    PLATFORM_HELP,
    FOLLOW_UP,
    OUT_OF_SCOPE;

    public boolean isAdvice() {
        return this == CAREER_ADVICE || this == CV_ADVICE
                || this == INTERVIEW_PREPARATION || this == SALARY_ADVICE;
    }
}
