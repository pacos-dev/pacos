package org.pacos.base.automation;

import java.util.ArrayList;
import java.util.List;

import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.Binder;
import org.junit.jupiter.api.Test;
import org.pacos.base.utils.LoggerAppender;
import org.pacos.base.utils.ObjectMapperUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExecutableBlockTest {

    @Test
    void whenGetNameThenReturnBlockName() {
        TestExecutableBlock block = new TestExecutableBlock();
        assertEquals("test", block.basicData().name());
    }

    @Test
    void whenGetBlockTypeThenReturnStableType() {
        TestExecutableBlock block = new TestExecutableBlock();
        assertEquals("testName", block.basicData().blockType());
    }

    @Test
    void whenGetDisplayGroupThenReturnDefinedGroup() {
        TestExecutableBlock block = new TestExecutableBlock();
        assertEquals("testGroup", block.basicData().group()[0]);
    }

    @Test
    void whenCreateFormForEmptyBeanJsonThenBuildFormWithoutException() {
        TestExecutableBlock block = new TestExecutableBlock();
        VerticalLayout layoutComponent = new VerticalLayout();

        Binder<TestBean> binder = block.blockForm().createForm(layoutComponent, "", new ArrayList<>());

        assertNotNull(binder);
        assertEquals(2, binder.getFields().count());
    }

    @Test
    void whenCreateFormForEmptyBeanJsonThenFormFieldsIsNotFilled() {
        TestExecutableBlock block = new TestExecutableBlock();
        VerticalLayout layoutComponent = new VerticalLayout();

        Binder<TestBean> binder = block.blockForm().createForm(layoutComponent, "", new ArrayList<>());

        assertNotNull(binder);
        assertEquals("", ((TextField) layoutComponent.getComponentAt(0)).getValue());
        assertEquals(null, ((IntegerField) layoutComponent.getComponentAt(1)).getValue());
    }

    @Test
    void whenCreateFormForEmptyJsonThenFormFieldsIsNotFilled() {
        TestExecutableBlock block = new TestExecutableBlock();
        VerticalLayout layoutComponent = new VerticalLayout();

        Binder<TestBean> binder = block.blockForm().createForm(layoutComponent, "{}", new ArrayList<>());

        assertNotNull(binder);
        assertEquals("", ((TextField) layoutComponent.getComponentAt(0)).getValue());
        assertEquals(null, ((IntegerField) layoutComponent.getComponentAt(1)).getValue());
    }

    @Test
    void whenCreateFormFromJsonThenFormFieldsIsFilled() {

        TestExecutableBlock block = new TestExecutableBlock();
        VerticalLayout layoutComponent = new VerticalLayout();
        TestBean testBean = new TestBean();
        testBean.setName("testName");
        testBean.setAge(10);
        String testBeanJson = ObjectMapperUtils.getMapper(TestBean.class).writeValueAsString(testBean);


        Binder<TestBean> binder = block.blockForm().createForm(layoutComponent,
                testBeanJson,
                new ArrayList<>());

        assertNotNull(binder);
        assertEquals("testName", ((TextField) layoutComponent.getComponentAt(0)).getValue());
        assertEquals(10, ((IntegerField) layoutComponent.getComponentAt(1)).getValue());
    }

    @Test
    void whenErrorWhileReadingBeanThenLogExceptionWithoutThrowing() {

        LoggerAppender appender = new LoggerAppender(BlockFormHandler.class);
        TestExecutableBlock block = new TestExecutableBlock();
        VerticalLayout layoutComponent = new VerticalLayout();


        assertDoesNotThrow(() -> block.blockForm().createForm(layoutComponent,
                "{\"name\":asd}",
                new ArrayList<>()));

        assertTrue(appender.getLogs().get(0).contains("Unrecognized token 'asd': "));
    }

    @Test
    void whenExecuteThenParseJson() throws Exception {
        TestBean testBean = new TestBean();
        testBean.setName("testName");
        testBean.setAge(10);
        String testBeanJson = ObjectMapperUtils.getMapper(TestBean.class).writeValueAsString(testBean);
        LoggerAppender appender = new LoggerAppender(TestExecutableBlock.class);
        TestExecutableBlock block = new TestExecutableBlock();

        block.execute(null, List.of(),testBeanJson);

        assertEquals("Executing TestBean{name='testName', age=10}",appender.getLogs().get(0));
    }
}
