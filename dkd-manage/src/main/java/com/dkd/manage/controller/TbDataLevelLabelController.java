package com.dkd.manage.controller;

import com.dkd.common.annotation.Log;
import com.dkd.common.core.controller.BaseController;
import com.dkd.common.core.domain.AjaxResult;
import com.dkd.common.core.page.TableDataInfo;
import com.dkd.common.enums.BusinessType;
import com.dkd.manage.domain.DataLevelLabel;
import com.dkd.manage.service.IDataLevelLabelService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 数据等级标注管理 Controller
 * 
 * @author ruoyi
 * @date 2025-12-16
 */
@RestController
@RequestMapping("/data_level")
public class TbDataLevelLabelController extends BaseController {

    @Autowired
    private IDataLevelLabelService dataLevelLabelService;

    /**
     * 查询数据等级标注列表
     * 
     * @param dataLevelLabel 数据等级标注对象
     * @return 数据等级标注集合
     */
    @PreAuthorize("@ss.hasPermi('system:level:list')")
    @GetMapping("/list")
    public TableDataInfo list(DataLevelLabel dataLevelLabel)
    {
        startPage();
        List<DataLevelLabel> list = dataLevelLabelService.selectDataLevelLabelList(dataLevelLabel);
        return getDataTable(list);
    }

    /**
     * 新增数据等级标注
     * 
     * @param dataLevelLabel 数据等级标注对象
     * @return 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:level:add')")
    @Log(title = "保存等级标注", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody DataLevelLabel dataLevelLabel)
    {
        // 1. 【批量查重】去数据库看看，这一批里有没有已经存在的
        List<DataLevelLabel> existingList = dataLevelLabelService.checkBatchUnique(dataLevelLabel);
        List<DataLevelLabel> sameLevelList = dataLevelLabel.getSameLevelList();

        boolean hasConflict = existingList != null && !existingList.isEmpty();
        boolean hasSameLevel = sameLevelList != null && !sameLevelList.isEmpty();

        // 2. 【重复/冲突处理】有任何重复，都给前端弹窗确认（而不是直接异常拦截）
        if ((hasConflict || hasSameLevel) && !dataLevelLabel.isForceUpdate()) {

            // --- 组装返回给前端的“坏数据 ”清单 ---
            AjaxResult result = AjaxResult.success("检测到重复内容，请确认是否覆盖");

            // 告诉前端：需要弹窗
            result.put("needConfirm", true);

            // ★★★ 核心：把所有重复的数据都返给前端 ★★★
            // 前端拿到这个 List，就可以遍历显示：
            // "【1001-事件1】当前:核心"
            // "【1002-事件2】当前:重要"
            if (hasConflict) {
                result.put("existingList", existingList); // 需要覆盖的（等级不同）
            } else {
                result.put("existingList", new ArrayList<>());
            }

            // 同等级的提示也带回去，让前端一次性展示
            if (hasSameLevel) {
                result.put("sameLevelList", sameLevelList); // 已经是相同等级的重复
            }

            // 生成你要的弹窗提示文案
            result.put("confirmMsg", buildConfirmMsg(dataLevelLabel, existingList, sameLevelList));
            return result;
        }
        return toAjax(dataLevelLabelService.insertDataLevelLabel(dataLevelLabel));
    }

    /**
     * 生成弹窗提示：
     * 提示：当前选择已有重复内容（1001、1002、1005），是否一同设置为重要等级，如设置重要等级会覆盖2025年12月4日（1001、1002）
     */
    private String buildConfirmMsg(DataLevelLabel input, List<DataLevelLabel> conflictList, List<DataLevelLabel> sameLevelList) {
        boolean hasConflict = conflictList != null && !conflictList.isEmpty();
        boolean hasSameLevel = sameLevelList != null && !sameLevelList.isEmpty();

        List<DataLevelLabel> allDup = new ArrayList<>();
        if (hasConflict) allDup.addAll(conflictList);
        if (hasSameLevel) allDup.addAll(sameLevelList);

        String levelCn = toLevelCn(input.getDataLevel());
        String dupStr = joinKeys(input, allDup);

        // 没有需要覆盖的（全是同等级重复），就给个提示即可
        if (!hasConflict) {
            return "提示：当前选择已有重复内容（" + dupStr + "），无需重复设置。";
        }

        Date coverDate = maxOperateTime(conflictList);
        String coverDateStr = coverDate != null ? new SimpleDateFormat("yyyy年MM月dd日").format(coverDate) : "";
        String coverStr = joinKeys(input, conflictList);

        return "提示：当前选择已有重复内容（" + dupStr + "），是否一同设置为" + levelCn + "等级，如设置"
                + levelCn + "等级会覆盖" + coverDateStr + "（" + coverStr + "）";
    }

    private String toLevelCn(String level) {
        if (level == null) return "";
        switch (level) {
            case "IMPORTANT":
                return "重要";
            case "CORE":
                return "核心";
            default:
                return level;
        }
    }

    /**
     * 组合展示键：
     * - 单事件多渠道：展示渠道号（1001、1002）
     * - 单渠道多事件：展示事件编码（E01、E02）
     * - 其它：展示 1001-E01
     */
    private String keyOf(DataLevelLabel input, DataLevelLabel item) {
        int eventSize = input.getEventCodes() == null ? 0 : input.getEventCodes().size();
        int channelSize = input.getChannelIds() == null ? 0 : input.getChannelIds().size();
        if (eventSize == 1 && channelSize > 1) {
            return item.getChannelId();
        }
        if (channelSize == 1 && eventSize > 1) {
            return item.getEventCode();
        }
        return item.getChannelId() + "-" + item.getEventCode();
    }

    private String joinKeys(DataLevelLabel input, List<DataLevelLabel> list) {
        if (list == null || list.isEmpty()) return "";
        Set<String> set = new LinkedHashSet<>();
        for (DataLevelLabel item : list) {
            set.add(keyOf(input, item));
        }
        StringBuilder sb = new StringBuilder();
        for (String s : set) {
            if (sb.length() > 0) sb.append("、");
            sb.append(s);
        }
        return sb.toString();
    }

    private Date maxOperateTime(List<DataLevelLabel> list) {
        if (list == null || list.isEmpty()) return null;
        Date max = null;
        for (DataLevelLabel item : list) {
            Date t = item.getUpdateTime() != null ? item.getUpdateTime() : item.getCreateTime();
            if (t == null) continue;
            if (max == null || t.after(max)) {
                max = t;
            }
        }
        return max;
    }

    /**
     * 修改数据等级标注
     * 
     * @param dataLevelLabel 数据等级标注对象
     * @return 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:level:edit')")
    @Log(title = "数据等级标注", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody DataLevelLabel dataLevelLabel)
    {
        return toAjax(dataLevelLabelService.updateDataLevelLabel(dataLevelLabel));
    }

    /**
     * 删除数据等级标注
     * 
     * @param id 数据等级标注主键
     * @return 操作结果
     */
    @PreAuthorize("@ss.hasPermi('system:level:remove')")
    @Log(title = "数据等级标注", businessType = BusinessType.DELETE)
    @DeleteMapping("/{id}")
    public AjaxResult remove(@PathVariable Long id)
    {
        return toAjax(dataLevelLabelService.deleteDataLevelLabelById(id));
    }

    /**
     * 获取事件类型下拉列表
     */
    @GetMapping("/options")
    public AjaxResult getOptions()
    {
        DataLevelLabel dataLevelLabel = new DataLevelLabel();

        // 1. 查出不重复的事件 Code 列表
        List<String> eventCodes = dataLevelLabelService.selectAllEventCodes();
        // 2. 存入实体类的 eventCodes 字段
        dataLevelLabel.setEventCodes(eventCodes);

        // 3. 查出不重复的渠道 ID 列表
        List<String> channelIds = dataLevelLabelService.selectAllChannelIds();
        // 4. 存入实体类的 channelIds 字段
        dataLevelLabel.setChannelIds(channelIds);

        return success(dataLevelLabel);
    }
}