package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** 快讯分桶：空桶即空态（B-1）、全局桶只做一次性迁移（B-7）。 */
public class NewsBucketPolicyTest {

    private static Models.News news(String id) {
        return new Models.News(id, "标题" + id, "校园快讯", "11-29", "", "", 0);
    }

    @Test
    public void 当前桶为空时返回空列表不回退全局() {
        List<Models.News> empty = new ArrayList<>();
        List<Models.News> shown = NewsBucketPolicy.displayFor(empty);
        assertTrue(shown.isEmpty());
    }

    @Test
    public void 当前桶不为空时原样返回() {
        List<Models.News> bucket = new ArrayList<>();
        bucket.add(news("n1"));
        List<Models.News> shown = NewsBucketPolicy.displayFor(bucket);
        assertEquals(1, shown.size());
        assertSame(bucket, shown);
    }

    @Test
    public void 空引用也返回空列表而不是异常() {
        assertTrue(NewsBucketPolicy.displayFor(null).isEmpty());
    }

    @Test
    public void 迁移只在没迁移过且目标桶空且旧桶有数据时发生() {
        assertTrue(NewsBucketPolicy.needsMigration(false, true, true));
        assertFalse(NewsBucketPolicy.needsMigration(true, true, true));   // 迁移过就不再读旧桶
        assertFalse(NewsBucketPolicy.needsMigration(false, false, true)); // 目标桶已有数据不覆盖
        assertFalse(NewsBucketPolicy.needsMigration(false, true, false)); // 旧桶没数据无可迁移
    }
}
