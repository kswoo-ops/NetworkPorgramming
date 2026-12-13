                                if (this != host) {
                                    this.isReady = true;
                                }
                            }
                            ServerEx.broadcastUserList();
                        }
                        // 4. 게임 준비 취소 처리 (방장 제외 참가자)
                        else if ("PLAYER_UNREADY".equals(msgStr)) {
                            synchronized (clients) {
                                if (this != host) {
                                    this.isReady = false;
                                }
                            }
                            ServerEx.broadcastUserList();
                        }
                        // 5. 방장의 게임 시작 요청 처리
                        else if ("START_GAME".equals(msgStr)) {
                            tryStartGame();
                        }
                        // 6. 결과 히스토리 투표 완료 처리
                        else if ("PLAY_HISTORY".equals(msgStr)) {
                            startHistory(this);
                        } else if (msgStr.startsWith("VOTE_SUBMIT:")) {
                            try {
                                int chosenIdx = Integer.parseInt(msgStr.substring(12).trim());
                                boolean accepted = false;
                                synchronized (clients) {
                                    if (votingInProgress && !this.voteSubmitted
                                            && chosenIdx >= 0 && chosenIdx < lastResultBooks.size()) {
                                        this.votedBookIndex = chosenIdx;
                                        this.voteSubmitted = true;
                                        accepted = true;
                                    }
                                }
                                if (accepted) {
                                    System.out.println("[투표 완료] " + nickName + " -> " + (chosenIdx + 1) + "번 히스토리");
                                    ServerEx.checkAndBroadcastVoteProgress();
                                }
                            } catch (NumberFormatException ignored) {
                            }
                        }


                    } else if (obj instanceof SketchMessage) {
                        if (!this.joined) continue;
                        SketchMessage msg = (SketchMessage) obj;

                        if ("PASS_PAGE".equals(msg.getType())) {
                            synchronized(clients) {
                                if(!gameInProgress || !roster.contains(this) || round>=roster.size() || readyToSwap || msg.getPageIndex()!=round || !Objects.equals(msg.getOwnerId(),currentBookOwnerId)) continue;
                                List<byte[]> incoming=msg.getAllPagesData(); List<String> texts=msg.getTextContents();
                                if(incoming==null || incoming.size()!=round+1 || texts==null || texts.size()!=round+1) continue;
                                currentBookPages.add(incoming.get(round)); currentTextContents.add(texts.get(round)); readyToSwap=true;
                                advance();
                            }
                        }
                    }
                }
            } catch (EOFException e) {
                System.out.println("[연결 종료 - EOF] " + nickName);
            } catch (Exception e) {
                System.out.println("[연결 종료 - 오류] " + nickName);
                e.printStackTrace();
            } finally {
                boolean needBroadcast = false;
                boolean needVoteRecheck = false;
                synchronized (clients) {
                    clients.remove(this);
                    needVoteRecheck = votingInProgress;
                    if(gameInProgress && !votingInProgress && roster.contains(this)){
                        ++generation; gameInProgress=false;
                        for(ClientHandler c:roster) if(c!=this){sendToClient(c,new SketchMessage("GAME_ABORT",null)); c.isReady=false;}
                        roster=new ArrayList<>();
                    }
                    if (host == this) {
                        host = null;
                        for (ClientHandler c : clients) {
                            if (c.joined) {
                                host = c;
                                host.isReady = false;
                                break;
                            }
                        }
                        if (host != null) {
                            System.out.println("[방장 변경] " + host.nickName);
                        }
                    }
                    if (this.joined) {
                        needBroadcast = true;
                        needVoteRecheck = votingInProgress;
                        boolean anyJoined = false;
                        for (ClientHandler c : clients) {
                            if (c.joined) {
                                anyJoined = true;
                                break;
                            }
                        }
                        if (!anyJoined) {
                            gameInProgress = false;
                            votingInProgress = false;
                        }
                    }
                }
                closeQuietly();
                if (needVoteRecheck) checkAndBroadcastVoteProgress();
                if (needBroadcast) {
                    System.out.println("[퇴장] " + nickName);
                    ServerEx.broadcastUserList();
                }
            }
        }
    }
}