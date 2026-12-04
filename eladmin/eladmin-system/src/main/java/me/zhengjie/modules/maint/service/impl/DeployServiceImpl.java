/*
 *  Copyright 2019-2025 Zheng Jie
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package me.zhengjie.modules.maint.service.impl;

import cn.hutool.core.date.DatePattern;
import cn.hutool.core.date.DateUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.zhengjie.exception.BadRequestException;
import me.zhengjie.modules.maint.domain.App;
import me.zhengjie.modules.maint.domain.Deploy;
import me.zhengjie.modules.maint.domain.DeployHistory;
import me.zhengjie.modules.maint.domain.Server;
import me.zhengjie.modules.maint.domain.dto.DeployQueryCriteria;
import me.zhengjie.modules.maint.mapper.DeployMapper;
import me.zhengjie.modules.maint.mapper.DeployServerMapper;
import me.zhengjie.modules.maint.service.DeployHistoryService;
import me.zhengjie.modules.maint.service.DeployService;
import me.zhengjie.modules.maint.service.ServerService;
import me.zhengjie.modules.maint.util.DeployFilePaths;
import me.zhengjie.modules.maint.util.ExecuteShellUtil;
import me.zhengjie.modules.maint.util.ScpClientUtil;
import me.zhengjie.modules.maint.domain.enums.MsgType;
import me.zhengjie.modules.maint.service.websocket.SocketMsg;
import me.zhengjie.modules.maint.service.websocket.WebSocketServer;
import me.zhengjie.utils.FileUtil;
import me.zhengjie.utils.PageResult;
import me.zhengjie.utils.PageUtil;
import me.zhengjie.utils.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * @author zhanghouying
 * @date 2019-08-24
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeployServiceImpl extends ServiceImpl<DeployMapper, Deploy> implements DeployService {

	private final String FILE_SEPARATOR = "/";
	private final DeployMapper deployMapper;
	private final DeployServerMapper deployServerMapper;
	private final ServerService serverService;
	private final DeployHistoryService deployHistoryService;
	/**
	 * 循环次数
	 */
	private final Integer count = 30;

	@Override
	public PageResult<Deploy> queryAll(DeployQueryCriteria criteria, Page<Object> page) {
		criteria.setOffset(page.offset());
		List<Deploy> deploys = deployMapper.findAll(criteria);
		Long total = deployMapper.countAll(criteria);
		return PageUtil.toPage(deploys, total);
	}

	@Override
	public List<Deploy> queryAll(DeployQueryCriteria criteria) {
		return deployMapper.findAll(criteria);
	}

	@Override
	@Transactional(rollbackFor = Exception.class)
	public void create(Deploy resources) {
		resources.setAppId(resources.getApp().getId());
		save(resources);
		// 保存关联关系
		deployServerMapper.insertData(resources.getId(), resources.getDeploys());
	}

	@Override
	@Transactional(rollbackFor = Exception.class)
	public void update(Deploy resources) {
		Deploy deploy = getById(resources.getId());
		deploy.copy(resources);
		saveOrUpdate(deploy);
		// 更新关联关系
		deployServerMapper.deleteByDeployId(resources.getId());
		deployServerMapper.insertData(resources.getId(), resources.getDeploys());
	}

	@Override
	@Transactional(rollbackFor = Exception.class)
	public void delete(Set<Long> ids) {
		removeBatchByIds(ids);
		// 删除关联
		deployServerMapper.deleteByDeployIds(ids);
	}

	@Override
	public void deploy(String fileSavePath, Long id) {
		deployApp(fileSavePath, id);
	}

	/**
	 * @param fileSavePath 本机路径
	 * @param id ID
	 */
	private void deployApp(String fileSavePath, Long id) {
		Deploy deploy = deployMapper.getDeployById(id);
		if (deploy == null) {
			sendMsg("部署信息不存在", MsgType.ERROR);
			throw new BadRequestException("部署信息不存在");
		}
		App app = deploy.getApp();
		if (app == null) {
			sendMsg("包对应应用信息不存在", MsgType.ERROR);
			throw new BadRequestException("包对应应用信息不存在");
		}
		int port = app.getPort();
		//这个是服务器部署路径
		String uploadPath = app.getUploadPath();
		StringBuilder sb = new StringBuilder();
		String msg;
		Set<Server> deploys = deploy.getDeploys();
		for (Server server : deploys) {
			String ip = server.getIp();
			ExecuteShellUtil executeShellUtil = getExecuteShellUtil(ip);
			//判断是否第一次部署
			boolean flag = checkFile(executeShellUtil, app);
			//第一步要确认服务器上有这个目录
			executeShellUtil.execute("mkdir -p " + app.getUploadPath());
			executeShellUtil.execute("mkdir -p " + app.getBackupPath());
			executeShellUtil.execute("mkdir -p " + app.getDeployPath());
			//上传文件
			msg = String.format("登陆到服务器:%s", ip);
			ScpClientUtil scpClientUtil = getScpClientUtil(ip);
			log.info(msg);
			sendMsg(msg, MsgType.INFO);
			msg = String.format("上传文件到服务器:%s<br>目录:%s下，请稍等...", ip, uploadPath);
			sendMsg(msg, MsgType.INFO);
			scpClientUtil.putFile(fileSavePath, uploadPath);
			if (flag) {
				sendMsg("停止原来应用", MsgType.INFO);
				//停止应用
				stopApp(port, executeShellUtil);
				sendMsg("备份原来应用", MsgType.INFO);
				//备份应用
				backupApp(executeShellUtil, ip, app.getDeployPath()+FILE_SEPARATOR, app.getName(), app.getBackupPath()+FILE_SEPARATOR, id);
			}
			sendMsg("部署应用", MsgType.INFO);
			//部署文件,并启动应用
			String deployScript = app.getDeployScript();
			executeShellUtil.execute(deployScript);
			sleep(3);
			sendMsg("应用部署中，请耐心等待部署结果，或者稍后手动查看部署状态", MsgType.INFO);
			int i  = 0;
			boolean result = false;
			// 由于启动应用需要时间，所以需要循环获取状态，如果超过30次，则认为是启动失败
			while (i++ < count){
				result = checkIsRunningStatus(port, executeShellUtil);
				if(result){
					break;
				}
				// 休眠6秒
				sleep(6);
			}
			sb.append("服务器:").append(server.getName()).append("<br>应用:").append(app.getName());
			sendResultMsg(result, sb);
			executeShellUtil.close();
		}
	}

	private void sleep(int second) {
		try {
			Thread.sleep(second * 1000L);
		} catch (InterruptedException e) {
			log.error(e.getMessage(),e);
		}
	}

	private void backupApp(ExecuteShellUtil executeShellUtil, String ip, String fileSavePath, String appName, String backupPath, Long id) {
		Timestamp backupTime = Timestamp.from(Instant.now().truncatedTo(ChronoUnit.SECONDS));
		String deployDate = DateUtil.format(backupTime, DatePattern.PURE_DATETIME_PATTERN);
		StringBuilder sb = new StringBuilder();
		backupPath += appName + FILE_SEPARATOR + deployDate + "\n";
		sb.append("mkdir -p ").append(backupPath);
		sb.append("mv -f ").append(fileSavePath);
		sb.append(appName).append(" ").append(backupPath);
		log.info("备份应用脚本:" + sb.toString());
		executeShellUtil.execute(sb.toString());
		//还原信息入库
		DeployHistory deployHistory = new DeployHistory();
		deployHistory.setAppName(appName);
		deployHistory.setDeployUser(SecurityUtils.getCurrentUsername());
		deployHistory.setIp(ip);
		deployHistory.setDeployId(id);
		deployHistory.setDeployDate(backupTime);
		deployHistoryService.create(deployHistory);
	}

	/**
	 * 停App
	 *
	 * @param port 端口
	 * @param executeShellUtil /
	 */
	private void stopApp(int port, ExecuteShellUtil executeShellUtil) {
		//发送停止命令
		executeShellUtil.execute(String.format("lsof -i :%d|grep -v \"PID\"|awk '{print \"kill -9\",$2}'|sh", port));

	}

	/**
	 * 指定端口程序是否在运行
	 *
	 * @param port 端口
	 * @param executeShellUtil /
	 * @return true 正在运行  false 已经停止
	 */
	private boolean checkIsRunningStatus(int port, ExecuteShellUtil executeShellUtil) {
		String result = executeShellUtil.executeForResult(String.format("fuser -n tcp %d", port));
		return result.indexOf("/tcp:")>0;
	}

	private void sendMsg(String msg, MsgType msgType) {
		try {
			WebSocketServer.sendInfo(new SocketMsg(msg, msgType), "deploy");
		} catch (IOException e) {
			log.error(e.getMessage(),e);
		}
	}

	@Override
	public String serverStatus(Deploy resources) {
		Set<Server> servers = resources.getDeploys();
		App app = resources.getApp();
		for (Server server : servers) {
			StringBuilder sb = new StringBuilder();
			ExecuteShellUtil executeShellUtil = getExecuteShellUtil(server.getIp());
			sb.append("服务器:").append(server.getName()).append("<br>应用:").append(app.getName());
			boolean result = checkIsRunningStatus(app.getPort(), executeShellUtil);
			if (result) {
				sb.append("<br>正在运行");
				sendMsg(sb.toString(), MsgType.INFO);
			} else {
				sb.append("<br>已停止!");
				sendMsg(sb.toString(), MsgType.ERROR);
			}
			log.info(sb.toString());
			executeShellUtil.close();
		}
		return "执行完毕";
	}

	private boolean checkFile(ExecuteShellUtil executeShellUtil, App app) {
		String deployPath = app.getDeployPath();
		String appName = app.getName();
		// 使用安全的命令执行方式，避免直接拼接字符串，https://github.com/elunez/eladmin/issues/873
		String[] command = {"find", deployPath, "-name", appName};
		String result = executeShellUtil.executeForResult(Arrays.toString(command));
		return result.contains(appName);
	}

	@Override
	public String startServer(Long deployId) {
		if (deployId == null || deployId < 1) {
			throw new BadRequestException("请选择要启动的部署");
		}
		Deploy deployment = deployMapper.getDeployById(deployId);
		if (deployment == null) {
			throw new BadRequestException("部署信息不存在");
		}
		App app = deployment.getApp();
		if (app == null) {
			throw new BadRequestException("应用信息不存在");
		}
		Integer port = app.getPort();
		String startScript = app.getStartScript();
		if (port == null || port < 1 || port > 65535 || startScript == null || startScript.trim().isEmpty()) {
			throw new BadRequestException("应用端口或启动脚本配置无效");
		}

		Set<Server> servers = deployment.getDeploys();
		if (servers == null || servers.isEmpty()) {
			throw new BadRequestException("部署未关联服务器");
		}
		if (servers.stream().anyMatch(server -> server == null || server.getIp() == null || server.getIp().trim().isEmpty()
				|| server.getPort() == null || server.getPort() < 1 || server.getPort() > 65535
				|| server.getAccount() == null || server.getAccount().trim().isEmpty())) {
			throw new BadRequestException("部署关联的服务器配置无效");
		}

		for (Server server : servers) {
			ExecuteShellUtil shell = new ExecuteShellUtil(
					server.getIp(), server.getAccount(), server.getPassword(), server.getPort());
			try {
				StringBuilder resultMessage = new StringBuilder("服务器:").append(server.getName())
						.append("<br>应用:").append(app.getName());
				// 防止重复启动，先停止该应用。
				stopApp(port, shell);
				sendMsg("下发启动命令", MsgType.INFO);
				shell.execute(startScript);
				sleep(3);
				sendMsg("应用启动中，请耐心等待启动结果，或者稍后手动查看运行状态", MsgType.INFO);
				boolean running = false;
				for (int i = 0; i < count; i++) {
					running = checkIsRunningStatus(port, shell);
					if (running) {
						break;
					}
					sleep(6);
				}
				sendResultMsg(running, resultMessage);
				log.info(resultMessage.toString());
			} finally {
				shell.close();
			}
		}
		return "执行完毕";
	}

	/**
	 * 停止服务
	 * @param resources /
	 * @return /
	 */
	@Override
	public String stopServer(Deploy resources) {
		Set<Server> deploys = resources.getDeploys();
		App app = resources.getApp();
		for (Server deploy : deploys) {
			StringBuilder sb = new StringBuilder();
			ExecuteShellUtil executeShellUtil = getExecuteShellUtil(deploy.getIp());
			sb.append("服务器:").append(deploy.getName()).append("<br>应用:").append(app.getName());
			sendMsg("下发停止命令", MsgType.INFO);
			//停止应用
			stopApp(app.getPort(), executeShellUtil);
			sleep(1);
			boolean result = checkIsRunningStatus(app.getPort(), executeShellUtil);
			if (result) {
				sb.append("<br>关闭失败!");
				sendMsg(sb.toString(), MsgType.ERROR);
			} else {
				sb.append("<br>关闭成功!");
				sendMsg(sb.toString(), MsgType.INFO);
			}
			log.info(sb.toString());
			executeShellUtil.close();
		}
		return "执行完毕";
	}

	@Override
	public String serverReduction(String historyId) {
		DeployHistory history = deployHistoryService.getById(historyId);
		if (history == null || history.getDeployId() == null || history.getDeployDate() == null
				|| history.getIp() == null || history.getIp().trim().isEmpty()) {
			throw new BadRequestException("备份记录不存在或不完整");
		}
		Deploy deployment = deployMapper.getDeployById(history.getDeployId());
		if (deployment == null) {
			throw new BadRequestException("部署信息不存在");
		}
		App app = deployment.getApp();
		String ip = history.getIp();
		if (app == null || !Objects.equals(app.getName(), history.getAppName())
				|| deployment.getDeploys() == null
				|| deployment.getDeploys().stream().noneMatch(server -> ip.equals(server.getIp()))) {
			throw new BadRequestException("备份记录与当前部署的应用或服务器不匹配");
		}

		Integer port = app.getPort();
		String startScript = app.getStartScript();
		if (port == null || port < 1 || port > 65535 || startScript == null || startScript.trim().isEmpty()) {
			throw new BadRequestException("应用端口或启动脚本配置无效");
		}

		String appName = history.getAppName();
		String version = DateUtil.format(history.getDeployDate(), DatePattern.PURE_DATETIME_PATTERN);
		String source = DeployFilePaths.shellArgument(
				DeployFilePaths.application(app.getBackupPath(), appName) + "/" + version + "/" + appName);
		String target = DeployFilePaths.shellArgument(DeployFilePaths.application(app.getDeployPath(), appName));
		String workDirectory = DeployFilePaths.directory(app.getDeployPath()) + "/.eladmin-restore-" + UUID.randomUUID();
		String work = DeployFilePaths.shellArgument(workDirectory);
		String prepared = DeployFilePaths.shellArgument(workDirectory + "/new");
		String previous = DeployFilePaths.shellArgument(workDirectory + "/previous");

		ExecuteShellUtil shell = getExecuteShellUtil(ip);
		boolean workCreated = false;
		boolean cleanup = true;
		try {
			if (shell.executeWithExitStatus("test -e " + source + " && mkdir -m 700 -- " + work) != 0) {
				throw new BadRequestException("备份文件不存在或无法创建还原目录");
			}
			workCreated = true;
			if (shell.executeWithExitStatus("cp -R -- " + source + " " + prepared) != 0) {
				throw new BadRequestException("复制备份失败，应用文件未变更");
			}

			sendMsg("停止原来应用", MsgType.INFO);
			stopApp(port, shell);
			sendMsg("还原应用", MsgType.INFO);
			// 备份复制成功后才替换应用，替换失败时尝试恢复原文件。
			cleanup = false;
			String replace = "if test -e " + target + " || test -L " + target + "; then mv -T -- "
					+ target + " " + previous + " || exit 1; fi; "
					+ "mv -T -- " + prepared + " " + target + " && exit 0; "
					+ "if test -e " + previous + " || test -L " + previous + "; then mv -T -- "
					+ previous + " " + target + " || exit 2; fi; exit 1";
			if (shell.executeWithExitStatus(replace) != 0) {
				throw new BadRequestException("替换应用失败，已保留远程还原目录");
			}

			sendMsg("启动应用", MsgType.INFO);
			shell.execute(startScript);
			sendMsg("应用启动中，请耐心等待启动结果，或者稍后手动查看启动状态", MsgType.INFO);
			boolean result = false;
			for (int i = 0; i < count; i++) {
				result = checkIsRunningStatus(port, shell);
				if (result) {
					break;
				}
				sleep(6);
			}
			cleanup = result;
			sendResultMsg(result, new StringBuilder("服务器:").append(ip).append("<br>应用:").append(appName));
			return "";
		} finally {
			try {
				if (workCreated && cleanup && shell.executeWithExitStatus("rm -rf -- " + work) != 0) {
					log.warn("清理部署还原目录 {} 失败，备份记录 ID: {}", workDirectory, historyId);
				} else if (workCreated && !cleanup) {
					log.warn("保留部署还原目录 {}，备份记录 ID: {}", workDirectory, historyId);
				}
			} finally {
				shell.close();
			}
		}
	}

	private ExecuteShellUtil getExecuteShellUtil(String ip) {
		Server server = serverService.findByIp(ip);
		if (server == null) {
			sendMsg("IP对应服务器信息不存在：" + ip, MsgType.ERROR);
			throw new BadRequestException("IP对应服务器信息不存在：" + ip);
		}
		return new ExecuteShellUtil(ip, server.getAccount(), server.getPassword(), server.getPort());
	}

	private ScpClientUtil getScpClientUtil(String ip) {
		Server server = serverService.findByIp(ip);
		if (server == null) {
			sendMsg("IP对应服务器信息不存在：" + ip, MsgType.ERROR);
			throw new BadRequestException("IP对应服务器信息不存在：" + ip);
		}
		return ScpClientUtil.getInstance(ip, server.getPort(), server.getAccount(), server.getPassword());
	}

	private void sendResultMsg(boolean result, StringBuilder sb) {
		if (result) {
			sb.append("<br>启动成功!");
			sendMsg(sb.toString(), MsgType.INFO);
		} else {
			sb.append("<br>启动失败!");
			sendMsg(sb.toString(), MsgType.ERROR);
		}
	}

	@Override
	public void download(List<Deploy> deploys, HttpServletResponse response) throws IOException {
		List<Map<String, Object>> list = new ArrayList<>();
		for (Deploy deploy : deploys) {
			Map<String,Object> map = new LinkedHashMap<>();
			map.put("应用名称", deploy.getApp().getName());
			map.put("服务器", deploy.getServers());
			map.put("部署日期", deploy.getCreateTime());
			list.add(map);
		}
		FileUtil.downloadExcel(list, response);
	}
}
