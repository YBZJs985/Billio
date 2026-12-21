package com.foldledger.lint;

import com.android.tools.lint.client.api.IssueRegistry;
import com.android.tools.lint.client.api.Vendor;
import com.android.tools.lint.detector.api.ApiKt;
import com.android.tools.lint.detector.api.Issue;
import java.util.List;

public final class DesignRegistry extends IssueRegistry {
    @Override public Vendor getVendor() { return new Vendor("FoldLedger"); }
    @Override public int getApi() { return ApiKt.CURRENT_API; }
    @Override public List<Issue> getIssues() { return List.of(DesignDetector.ISSUE); }
}
