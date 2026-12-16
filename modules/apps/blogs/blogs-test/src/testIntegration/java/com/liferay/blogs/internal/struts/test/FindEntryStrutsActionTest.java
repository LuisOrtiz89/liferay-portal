/**
 * SPDX-FileCopyrightText: (c) 2024 Liferay, Inc. https://liferay.com
 * SPDX-License-Identifier: LGPL-2.1-or-later OR LicenseRef-Liferay-DXP-EULA-2.0.0-2023-06
 */

package com.liferay.blogs.internal.struts.test;

import com.liferay.arquillian.extension.junit.bridge.junit.Arquillian;
import com.liferay.blogs.constants.BlogsPortletKeys;
import com.liferay.blogs.model.BlogsEntry;
import com.liferay.blogs.test.util.BlogsTestUtil;
import com.liferay.layout.test.util.LayoutTestUtil;
import com.liferay.portal.configuration.test.util.ConfigurationTestUtil;
import com.liferay.portal.kernel.model.Group;
import com.liferay.portal.kernel.model.Layout;
import com.liferay.portal.kernel.model.User;
import com.liferay.portal.kernel.security.permission.PermissionThreadLocal;
import com.liferay.portal.kernel.service.CompanyLocalServiceUtil;
import com.liferay.portal.kernel.service.ServiceContext;
import com.liferay.portal.kernel.service.UserLocalServiceUtil;
import com.liferay.portal.kernel.struts.StrutsAction;
import com.liferay.portal.kernel.test.TestInfo;
import com.liferay.portal.kernel.test.context.ContextUserReplace;
import com.liferay.portal.kernel.test.rule.AggregateTestRule;
import com.liferay.portal.kernel.test.rule.DeleteAfterTestRun;
import com.liferay.portal.kernel.test.util.GroupTestUtil;
import com.liferay.portal.kernel.test.util.RandomTestUtil;
import com.liferay.portal.kernel.test.util.ServiceContextTestUtil;
import com.liferay.portal.kernel.test.util.TestPropsValues;
import com.liferay.portal.kernel.test.util.UserTestUtil;
import com.liferay.portal.kernel.theme.ThemeDisplay;
import com.liferay.portal.kernel.util.HashMapDictionaryBuilder;
import com.liferay.portal.kernel.util.WebKeys;
import com.liferay.portal.test.log.LogCapture;
import com.liferay.portal.test.log.LogEntry;
import com.liferay.portal.test.log.LoggerTestUtil;
import com.liferay.portal.test.rule.Inject;
import com.liferay.portal.test.rule.LiferayIntegrationTestRule;

import java.util.List;

import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * @author João Victor Alves
 */
@RunWith(Arquillian.class)
public class FindEntryStrutsActionTest {

	@ClassRule
	@Rule
	public static final AggregateTestRule aggregateTestRule =
		new LiferayIntegrationTestRule();

	@AfterClass
	public static void tearDownClass() throws Exception {
		ConfigurationTestUtil.deleteConfiguration(_PID);
	}

	@Before
	public void setUp() throws Exception {
		UserTestUtil.setUser(TestPropsValues.getUser());

		_group = GroupTestUtil.addGroup();
	}

	@Test
	@TestInfo("LPD-120763")
	public void testExecute() throws Exception {
		ConfigurationTestUtil.saveConfiguration(
			_PID,
			HashMapDictionaryBuilder.<String, Object>put(
				"allowedDomains", new String[] {"*.google.com"}
			).put(
				"securityMode", "domain"
			).build());

		try (LogCapture logCapture = LoggerTestUtil.configureLog4JLogger(
				"com.liferay.portal.util.PortalImpl", LoggerTestUtil.WARN)) {

			Assert.assertNotEquals(
				"https://google.co", _execute("https://google.co"));

			List<LogEntry> logEntries = logCapture.getLogEntries();

			LogEntry logEntry = logEntries.get(0);

			Assert.assertEquals(
				"Redirect URL https://google.co is not allowed",
				logEntry.getMessage());

			Assert.assertEquals(logEntries.toString(), 1, logEntries.size());
		}

		Assert.assertEquals(
			"https://mail.google.com", _execute("https://mail.google.com"));

		_testExecuteWithDraftEntry();
		_testExecuteWithViewPermission();
		_testExecuteWithoutViewPermission();
	}

	private Layout _addLayout() throws Exception {
		Layout layout = LayoutTestUtil.addTypePortletLayout(_group);

		LayoutTestUtil.addPortletToLayout(layout, BlogsPortletKeys.BLOGS);

		return layout;
	}

	private String _execute(BlogsEntry blogsEntry, Layout layout, User user)
		throws Exception {

		try (ContextUserReplace contextUserReplace = new ContextUserReplace(
				user)) {

			MockHttpServletRequest mockHttpServletRequest =
				new MockHttpServletRequest();

			mockHttpServletRequest.addParameter(
				"entryId", String.valueOf(blogsEntry.getEntryId()));
			mockHttpServletRequest.addParameter(
				"noSuchEntryRedirect", _NO_SUCH_ENTRY_REDIRECT);

			ThemeDisplay themeDisplay = new ThemeDisplay();

			themeDisplay.setCompany(
				CompanyLocalServiceUtil.getCompany(_group.getCompanyId()));
			themeDisplay.setLayout(layout);
			themeDisplay.setPermissionChecker(
				PermissionThreadLocal.getPermissionChecker());
			themeDisplay.setScopeGroupId(_group.getGroupId());
			themeDisplay.setSiteGroupId(_group.getGroupId());
			themeDisplay.setUser(user);

			mockHttpServletRequest.setAttribute(
				WebKeys.THEME_DISPLAY, themeDisplay);

			mockHttpServletRequest.setRequestURI("/c/blogs/find_entry");

			MockHttpServletResponse mockHttpServletResponse =
				new MockHttpServletResponse();

			_editInfoItemStrutsAction.execute(
				mockHttpServletRequest, mockHttpServletResponse);

			return mockHttpServletResponse.getRedirectedUrl();
		}
	}

	private String _execute(String noSuchEntryRedirect) throws Exception {
		MockHttpServletRequest mockHttpServletRequest =
			new MockHttpServletRequest();

		mockHttpServletRequest.addParameter(
			"noSuchEntryRedirect", noSuchEntryRedirect);
		mockHttpServletRequest.setRequestURI(
			"/" + RandomTestUtil.randomString());

		ThemeDisplay themeDisplay = new ThemeDisplay();

		themeDisplay.setScopeGroupId(_group.getGroupId());

		mockHttpServletRequest.setAttribute(
			WebKeys.THEME_DISPLAY, themeDisplay);

		MockHttpServletResponse mockHttpServletResponse =
			new MockHttpServletResponse();

		_editInfoItemStrutsAction.execute(
			mockHttpServletRequest, mockHttpServletResponse);

		return mockHttpServletResponse.getRedirectedUrl();
	}

	private void _testExecuteWithDraftEntry() throws Exception {
		BlogsEntry blogsEntry = BlogsTestUtil.addEntryWithWorkflow(
			TestPropsValues.getUserId(), RandomTestUtil.randomString(), false,
			ServiceContextTestUtil.getServiceContext(_group.getGroupId()));
		Layout layout = _addLayout();

		Assert.assertEquals(
			_NO_SUCH_ENTRY_REDIRECT,
			_execute(
				blogsEntry, layout,
				UserLocalServiceUtil.getGuestUser(_group.getCompanyId())));

		String redirect = _execute(
			blogsEntry, layout, TestPropsValues.getUser());

		Assert.assertTrue(redirect.contains(blogsEntry.getUrlTitle()));
	}

	private void _testExecuteWithViewPermission() throws Exception {
		BlogsEntry blogsEntry = BlogsTestUtil.addEntryWithWorkflow(
			TestPropsValues.getUserId(), RandomTestUtil.randomString(), true,
			ServiceContextTestUtil.getServiceContext(_group.getGroupId()));
		Layout layout = _addLayout();

		String redirect = _execute(
			blogsEntry, layout,
			UserLocalServiceUtil.getGuestUser(_group.getCompanyId()));

		Assert.assertTrue(redirect.contains(blogsEntry.getUrlTitle()));
	}

	private void _testExecuteWithoutViewPermission() throws Exception {
		ServiceContext serviceContext =
			ServiceContextTestUtil.getServiceContext(_group.getGroupId());

		serviceContext.setAddGuestPermissions(false);

		BlogsEntry blogsEntry = BlogsTestUtil.addEntryWithWorkflow(
			TestPropsValues.getUserId(), RandomTestUtil.randomString(), true,
			serviceContext);

		Layout layout = _addLayout();

		Assert.assertEquals(
			_NO_SUCH_ENTRY_REDIRECT,
			_execute(
				blogsEntry, layout,
				UserLocalServiceUtil.getGuestUser(_group.getCompanyId())));

		String redirect = _execute(
			blogsEntry, layout, TestPropsValues.getUser());

		Assert.assertTrue(redirect.contains(blogsEntry.getUrlTitle()));
	}

	private static final String _NO_SUCH_ENTRY_REDIRECT =
		"/" + RandomTestUtil.randomString();

	private static final String _PID =
		"com.liferay.redirect.internal.configuration.RedirectURLConfiguration";

	@Inject(
		filter = "component.name=com.liferay.blogs.web.internal.struts.FindEntryStrutsAction"
	)
	private StrutsAction _editInfoItemStrutsAction;

	@DeleteAfterTestRun
	private Group _group;

}